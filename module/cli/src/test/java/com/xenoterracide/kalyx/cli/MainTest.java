// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  @TempDir
  private Path tempDir;

  @Test
  void runLocksAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);

    var exit = Main.run(new String[] { "lock", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("kalyx.lock")).isRegularFile();
  }

  @Test
  void runReturnsErrorWhenTheProjectCannotBeLocked() {
    assertThat(Main.run(new String[] { "lock", this.tempDir.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsUsageWhenNoVerbIsGiven() {
    assertThat(Main.run(new String[] {})).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageForAnUnknownVerb() {
    assertThat(Main.run(new String[] { "frobnicate", this.tempDir.toString() })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageWhenLockHasNoProjectRoot() {
    assertThat(Main.run(new String[] { "lock" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageWhenLockHasExtraArguments() {
    assertThat(Main.run(new String[] { "lock", this.tempDir.toString(), "--flag" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageWhenBuildHasNoProjectRoot() {
    assertThat(Main.run(new String[] { "build" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageWhenBuildHasExtraArguments() {
    assertThat(Main.run(new String[] { "build", this.tempDir.toString(), "extra" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsErrorWhenBuildHasNoLock() {
    assertThat(Main.run(new String[] { "build", this.tempDir.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runBuildsAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "build", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.app/classes/module-info.class")).isRegularFile();
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoSrc() throws IOException {
    var root = this.tempDir.resolve("no-src");
    Files.createDirectories(root);
    writeLock(root, "{\"artifacts\":[]}");

    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoModules() throws IOException {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/empty-dir"));
    writeLock(root, "{\"artifacts\":[]}");

    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsErrorWhenTheWorkspaceCompileFails() throws IOException {
    var root = this.tempDir.resolve("broken");
    Files.createDirectories(root.resolve("src/com.example.broken/main/java"));
    Files.writeString(root.resolve("src/com.example.broken/main/java/module-info.java"), "module broken {");
    writeLock(root, "{\"artifacts\":[]}");

    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsErrorWhenAPinnedFileIsMissing() throws IOException {
    var root = this.tempDir.resolve("cold-cache");
    Files.createDirectories(root);
    writeLock(
      root,
      """
      {"artifacts":[{"scope":"product","module":"com.example.gone","group":"com.example","artifact":"gone",\
      "version":"1.0.0","sha256":"%s","keyId":"","advisory":"OK"}]}
      """.formatted("0".repeat(64))
    );

    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsUsageWhenTestHasNoProjectRoot() {
    assertThat(Main.run(new String[] { "test" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsUsageWhenTestHasExtraArguments() {
    assertThat(Main.run(new String[] { "test", this.tempDir.toString(), "extra" })).isEqualTo(ExitCode.USAGE.value());
  }

  @Test
  void runReturnsErrorWhenTestHasNoLock() {
    assertThat(Main.run(new String[] { "test", this.tempDir.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsErrorWhenTestRunsBeforeBuild() throws IOException {
    var root = this.tempDir.resolve("unbuilt");
    writeJdkOnlyProject(root);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runTestsAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
  }

  @Test
  void runReturnsErrorWhenAModulesDirectoryNamesAnotherModule() throws IOException {
    var root = this.tempDir.resolve("renamed");
    writeJdkOnlyProject(root);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    Files.move(root.resolve("src/com.example.app"), root.resolve("src/renamed"));
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var err = new ByteArrayOutputStream();
    var original = System.err;
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    try {
      var exit = Main.run(new String[] { "test", root.toString() });

      assertThat(exit).isEqualTo(ExitCode.ERROR.value());
    } finally {
      System.setErr(original);
    }

    assertThat(err.toString(StandardCharsets.UTF_8)).contains("renamed").contains("com.example.app");
  }

  @Test
  void runReturnsErrorWhenTestFindsNoSrc() throws IOException {
    var root = this.tempDir.resolve("no-src");
    Files.createDirectories(root);
    writeLock(root, "{\"artifacts\":[]}");

    assertThat(Main.run(new String[] { "test", root.toString() })).isEqualTo(ExitCode.ERROR.value());
  }

  @Test
  void runReturnsErrorWhenTestFindsNoModules() throws IOException {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/empty-dir"));
    writeLock(root, "{\"artifacts\":[]}");

    assertThat(Main.run(new String[] { "test", root.toString() })).isEqualTo(ExitCode.ERROR.value());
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
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());
    assertThat(Main.run(new String[] { "build", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "test", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.ERROR.value());
  }

  private static void writeLock(Path root, String json) throws IOException {
    Files.writeString(root.resolve("kalyx.lock"), json);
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
}
