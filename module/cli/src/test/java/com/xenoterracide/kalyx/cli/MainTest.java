// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.lock.AdvisoryState;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  @TempDir
  private Path tempDir;

  @Test
  void runLocksAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);

    var exit = Main.execute("lock", root.toString());

    assertThat(exit).isEqualTo(0);
    assertThat(root.resolve("kalyx.lock")).isRegularFile();
  }

  @Test
  void runReturnsErrorWhenTheProjectCannotBeLocked() {
    assertThat(Main.execute("lock", this.tempDir.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsUsageWhenNoVerbIsGiven() {
    var outcome = execute();

    assertThat(outcome.exit()).isEqualTo(2);
    // the essential tokens, not picocli's exact formatting
    assertThat(outcome.err()).contains("Usage:").contains("lock").contains("build").contains("test");
  }

  @Test
  void runReturnsUsageForAnUnknownVerb() {
    var outcome = execute("frobnicate", this.tempDir.toString());

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("frobnicate");
  }

  @Test
  void runReturnsUsageWhenLockHasNoProjectRoot() {
    var outcome = execute("lock");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("lock").contains("<project-root>");
  }

  @Test
  void runReturnsUsageWhenLockHasExtraArguments() {
    var outcome = execute("lock", this.tempDir.toString(), "--flag");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("<project-root>");
  }

  @Test
  void runReturnsUsageWhenBuildHasNoProjectRoot() {
    var outcome = execute("build");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("build").contains("<project-root>");
  }

  @Test
  void runReturnsUsageWhenBuildHasExtraArguments() {
    var outcome = execute("build", this.tempDir.toString(), "extra");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("<project-root>");
  }

  @Test
  void runReturnsErrorWhenBuildHasNoLock() {
    assertThat(Main.execute("build", this.tempDir.toString())).isEqualTo(1);
  }

  @Test
  void runBuildsAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);
    assertThat(Main.execute("lock", root.toString())).isEqualTo(0);

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(0);
    assertThat(root.resolve("out/com.example.app/classes/module-info.class")).isRegularFile();
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoSrc() throws IOException {
    var root = this.tempDir.resolve("no-src");
    Files.createDirectories(root);
    writeLock(root, new KalyxLock(List.of()));

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoModules() throws IOException {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/empty-dir"));
    writeLock(root, new KalyxLock(List.of()));

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTheWorkspaceCompileFails() throws IOException {
    var root = this.tempDir.resolve("broken");
    Files.createDirectories(root.resolve("src/com.example.broken/main/java"));
    Files.writeString(root.resolve("src/com.example.broken/main/java/module-info.java"), "module broken {");
    writeLock(root, new KalyxLock(List.of()));

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenAPinnedFileIsMissing() throws IOException {
    var root = this.tempDir.resolve("cold-cache");
    Files.createDirectories(root);
    // the lock is written through the model, so this failure is the missing pin, never malformed
    // JSON
    writeLock(
      root,
      new KalyxLock(
        List.of(
          new LockedArtifact(
            "product",
            "com.example.gone",
            "com.example",
            "gone",
            "1.0.0",
            "0".repeat(64),
            "",
            AdvisoryState.OK
          )
        )
      )
    );

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsUsageWhenTestHasNoProjectRoot() {
    var outcome = execute("test");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("test").contains("<project-root>");
  }

  @Test
  void runReturnsUsageWhenTestHasExtraArguments() {
    var outcome = execute("test", this.tempDir.toString(), "extra");

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("Usage:").contains("<project-root>");
  }

  @Test
  void runReturnsErrorWhenTestHasNoLock() {
    assertThat(Main.execute("test", this.tempDir.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTestRunsBeforeBuild() throws IOException {
    var root = this.tempDir.resolve("unbuilt");
    writeJdkOnlyProject(root);
    assertThat(Main.execute("lock", root.toString())).isEqualTo(0);

    var exit = Main.execute("test", root.toString());

    assertThat(exit).isEqualTo(1);
  }

  @Test
  void runTestsAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);
    assertThat(Main.execute("lock", root.toString())).isEqualTo(0);
    assertThat(Main.execute("build", root.toString())).isEqualTo(0);

    var exit = Main.execute("test", root.toString());

    assertThat(exit).isEqualTo(0);
  }

  @Test
  void runReturnsErrorWhenAModulesDirectoryNamesAnotherModule() throws IOException {
    var root = this.tempDir.resolve("renamed");
    writeJdkOnlyProject(root);
    assertThat(Main.execute("lock", root.toString())).isEqualTo(0);
    Files.move(root.resolve("src/com.example.app"), root.resolve("src/renamed"));
    assertThat(Main.execute("build", root.toString())).isEqualTo(0);

    var err = new ByteArrayOutputStream();
    var original = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    try {
      var exit = Main.execute("test", root.toString());

      assertThat(exit).isEqualTo(1);
    } finally {
      System.setErr(original);
    }

    assertThat(err.toString(StandardCharsets.UTF_8)).contains("renamed").contains("com.example.app");
  }

  @Test
  void runReturnsErrorWhenTestFindsNoSrc() throws IOException {
    var root = this.tempDir.resolve("no-src");
    Files.createDirectories(root);
    writeLock(root, new KalyxLock(List.of()));

    assertThat(Main.execute("test", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTestFindsNoModules() throws IOException {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/empty-dir"));
    writeLock(root, new KalyxLock(List.of()));

    assertThat(Main.execute("test", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTheLockPinsNoFrameworkForASuite() throws IOException {
    var root = this.tempDir.resolve("framework-less");
    writeJdkOnlyProject(root);
    var testDir = root.resolve("src/com.example.app/test/java/com/example/app");
    Files.createDirectories(testDir);
    Files.writeString(
      testDir.resolve("AppWhiteboxTest.java"),
      """
      package com.example.app;

      import org.junit.jupiter.api.Test;

      class AppWhiteboxTest {
        @Test
        void noop() {}
      }
      """
    );
    assertThat(Main.execute("lock", root.toString())).isEqualTo(0);
    assertThat(Main.execute("build", root.toString())).isEqualTo(0);

    var exit = Main.execute("test", root.toString());

    assertThat(exit).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTheWorkspaceCannotBeListed() throws IOException {
    var root = this.tempDir.resolve("sealed-workspace");
    Files.createDirectories(root.resolve("src"));
    writeLock(root, new KalyxLock(List.of()));
    var src = root.resolve("src");
    var permissions = Files.getPosixFilePermissions(src);
    var err = new ByteArrayOutputStream();
    var original = System.err;
    int build;
    int test;
    try {
      Files.setPosixFilePermissions(src, PosixFilePermissions.fromString("---------"));
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      build = Main.execute("build", root.toString());
      test = Main.execute("test", root.toString());
    } finally {
      System.setErr(original);
      Files.setPosixFilePermissions(src, permissions);
    }

    assertThat(build).isEqualTo(1);
    assertThat(test).isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8))
      .contains("kalyx: could not compile the workspace of ")
      .contains("kalyx: could not test the workspace of ");
  }

  @Test
  void runReturnsErrorWhenTheBuiltDescriptorCannotBeRead() throws IOException {
    var root = this.tempDir.resolve("sealed-descriptor");
    writeJdkOnlyProject(root);
    writeLock(root, new KalyxLock(List.of()));
    assertThat(Main.execute("build", root.toString())).isEqualTo(0);
    var descriptor = root.resolve("out/com.example.app/classes/module-info.class");
    var permissions = Files.getPosixFilePermissions(descriptor);
    var err = new ByteArrayOutputStream();
    var original = System.err;
    int exit;
    try {
      Files.setPosixFilePermissions(descriptor, PosixFilePermissions.fromString("---------"));
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      exit = Main.execute("test", root.toString());
    } finally {
      System.setErr(original);
      Files.setPosixFilePermissions(descriptor, permissions);
    }

    assertThat(exit).isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("kalyx: could not read ");
  }

  @Test
  void runBuildsTwoModulesWhoseDependentSortsFirst() throws IOException {
    var root = this.tempDir.resolve("jdk-only-siblings");
    writeModule(root, "com.example.dep", List.of("com.example.provider"));
    writeModule(root, "com.example.provider", List.of());
    writeLock(root, new KalyxLock(List.of()));

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(0);
    assertThat(root.resolve("out/com.example.dep/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.provider/classes/module-info.class")).isRegularFile();
  }

  @Test
  void runFailsWhenTheWorkspaceRequiresCycle() throws IOException {
    var root = this.tempDir.resolve("cycle");
    writeModule(root, "com.example.alpha", List.of("com.example.beta"));
    writeModule(root, "com.example.beta", List.of("com.example.alpha"));
    writeLock(root, new KalyxLock(List.of()));
    var err = new ByteArrayOutputStream();
    var original = System.err;
    int exit;
    try {
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      exit = Main.execute("build", root.toString());
    } finally {
      System.setErr(original);
    }

    // the descriptor compile rejects the cycle before the order sort runs
    assertThat(exit).isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("kalyx: ").contains("cyclic dependence");
  }

  private static Outcome execute(String... args) {
    var err = new ByteArrayOutputStream();
    var original = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    int exit;
    try {
      exit = Main.execute(args);
    } finally {
      System.setErr(original);
    }
    return new Outcome(exit, err.toString(StandardCharsets.UTF_8));
  }

  private static void writeLock(Path root, KalyxLock lock) {
    lock.write(root.resolve("kalyx.lock"));
  }

  private static void writeModule(Path root, String module, List<String> requires) throws IOException {
    var source = root.resolve("src").resolve(module).resolve("main/java");
    Files.createDirectories(source);
    var directives = new StringBuilder();
    for (var required : requires) {
      directives.append("  requires ").append(required).append(";\n");
    }
    Files.writeString(source.resolve("module-info.java"), "module " + module + " {\n" + directives + "}\n");
  }

  private static void writeJdkOnlyProject(Path root) throws IOException {
    Files.createDirectories(root.resolve(".config/klx"));
    Files.writeString(
      root.resolve(".config/klx/pom.xml"),
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <groupId>com.example</groupId>
        <artifactId>jdk-only-parent</artifactId>
        <version>1.0.0</version>
        <packaging>pom</packaging>
      </project>
      """
    );
    Files.createDirectories(root.resolve("src/com.example.app/main/java"));
    Files.writeString(
      root.resolve("src/com.example.app/main/java/module-info.java"),
      """
      module com.example.app {
        requires java.logging;
      }
      """
    );
  }

  private record Outcome(int exit, String err) {}
}
