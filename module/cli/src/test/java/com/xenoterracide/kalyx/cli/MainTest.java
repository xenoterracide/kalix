// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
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
  void runReturnsNotImplementedForBuild() {
    assertThat(Main.run(new String[] { "build", this.tempDir.toString() })).isEqualTo(ExitCode.NOT_IMPLEMENTED.value());
  }

  @Test
  void runReturnsNotImplementedForTest() {
    assertThat(Main.run(new String[] { "test", this.tempDir.toString() })).isEqualTo(ExitCode.NOT_IMPLEMENTED.value());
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
