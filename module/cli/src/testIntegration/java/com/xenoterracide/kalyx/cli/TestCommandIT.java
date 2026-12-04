// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.lock.it.SampleProjects;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.module.ModuleDescriptor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestCommandIT {

  private static final String FAILING_TEST = """
  package com.example.app;

  import org.junit.jupiter.api.Test;
  import static org.junit.jupiter.api.Assertions.assertEquals;

  class GreeterWhiteboxTest {
    @Test
    void readsPackagePrivate() {
      assertEquals("goodbye", new Greeter().greet());
    }
  }
  """;

  private static final String HANGING_TEST = """
  package com.example.app;

  import org.junit.jupiter.api.Test;

  class GreeterWhiteboxTest {
    @Test
    void hangs() throws InterruptedException {
      Thread.sleep(Long.MAX_VALUE);
    }
  }
  """;

  private static final String BROKEN_TEST = """
  package com.example.app;

  import org.junit.jupiter.api.Test;
  import static org.junit.jupiter.api.Assertions.assertEquals;

  class GreeterWhiteboxTest {
    @Test
    void readsPackagePrivate() {
      assertEquals("hello", new Greeter().noSuchMethod());
    }
  }
  """;

  @TempDir
  private Path tempDir;

  @Test
  void testRunsTheSampleWhiteboxSuite() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    var patch = root.resolve("out/com.example.app/test-classes/com/example/app/GreeterWhiteboxTest.class");
    assertThat(patch).isRegularFile();
    try (var input = Files.newInputStream(root.resolve("out/com.example.app/classes/module-info.class"))) {
      // Review Focus 5: the production descriptor stays clean despite the module path carrying test pins
      assertThat(
        ModuleDescriptor.read(input).requires().stream().map(ModuleDescriptor.Requires::name)
      ).containsExactlyInAnyOrder("java.base", "org.apache.commons.lang3");
    }
  }

  @Test
  void testFailsWhenTheSampleSuiteFails() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    var whitebox = root.resolve("src/com.example.app/test/java/com/example/app/GreeterWhiteboxTest.java");
    Files.writeString(whitebox, FAILING_TEST);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void testFailsInOneLineWhenTheSuiteDoesNotCompile() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    var whitebox = root.resolve("src/com.example.app/test/java/com/example/app/GreeterWhiteboxTest.java");
    Files.writeString(whitebox, BROKEN_TEST);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var err = new ByteArrayOutputStream();
    var original = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    int exit;
    try {
      exit = Main.run(new String[] { "test", root.toString() });
    } finally {
      System.setErr(original);
    }

    assertThat(exit).isEqualTo(ExitCode.ERROR.value());
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("kalyx: ").contains("suite compile failed");
  }

  @Test
  void testFailsInOneLineWhenTheSuiteForkDoesNotExitInTime() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    var whitebox = root.resolve("src/com.example.app/test/java/com/example/app/GreeterWhiteboxTest.java");
    Files.writeString(whitebox, HANGING_TEST);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var err = new ByteArrayOutputStream();
    var original = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    int exit;
    try {
      exit = TestCommand.run(new String[] { "test", root.toString() }, Duration.ofMillis(500));
    } finally {
      System.setErr(original);
    }

    assertThat(exit).isEqualTo(ExitCode.ERROR.value());
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("kalyx: ").contains("did not exit within");
  }

  @Test
  void testRunsTheDependentSuiteWithTheSiblingObservable() throws IOException {
    var root = SampleProjects.writeSiblingsTo(this.tempDir);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    // the suite reads the dep's package-private member across the provider sibling
    var patch = root.resolve("out/com.example.dep/test-classes/com/example/dep/GreeterWhiteboxTest.class");
    assertThat(patch).isRegularFile();
  }
}
