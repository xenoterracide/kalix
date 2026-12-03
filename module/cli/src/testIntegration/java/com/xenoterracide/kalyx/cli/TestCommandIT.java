// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.lock.it.SampleProjects;
import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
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
}
