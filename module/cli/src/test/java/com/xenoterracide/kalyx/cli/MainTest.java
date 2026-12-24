// SPDX-FileCopyrightText: 2026 Caleb Cushing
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
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  @TempDir
  private Path tempDir;

  @Test
  void runReturnsUsageWhenNoVerbIsGiven() {
    var outcome = execute();

    assertThat(outcome.exit()).isEqualTo(2);
    // the essential tokens, not picocli's exact formatting
    assertThat(outcome.err()).contains("Usage:").contains("build").doesNotContain("lock").doesNotContain("test");
  }

  @Test
  void runReturnsUsageForAnUnknownVerb() {
    var outcome = execute("frobnicate", this.tempDir.toString());

    assertThat(outcome.exit()).isEqualTo(2);
    assertThat(outcome.err()).contains("frobnicate");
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
  void runReportsTheBuildsVersion() {
    var outcome = execute("--version");

    assertThat(outcome.exit()).isEqualTo(0);
    assertThat(outcome.out()).containsPattern("[0-9]+\\.[0-9]+\\.[0-9]+");
  }

  @Test
  void runBuildsAProjectWhoseDescriptorOnlyRequiresJdkModules() throws IOException {
    var root = this.tempDir.resolve("jdk-only");
    writeJdkOnlyProject(root);

    var outcome = execute("build", root.toString());

    assertThat(outcome.exit()).isEqualTo(0);
    assertThat(outcome.out()).isEmpty();
    assertThat(outcome.err()).isEmpty();
    assertThat(root.resolve("out/com.example.app/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(".local/share/klx/kalyx.lock")).doesNotExist();
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoSrc() throws IOException {
    var root = this.tempDir.resolve("no-src");
    Files.createDirectories(root);
    writeEmptyBom(root);

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenBuildFindsNoModules() throws IOException {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/empty-dir"));
    writeEmptyBom(root);

    assertThat(Main.execute("build", root.toString())).isEqualTo(1);
  }

  @Test
  void runReturnsErrorWhenTheWorkspaceCompileFails() throws IOException {
    var root = this.tempDir.resolve("broken");
    var source = root.resolve("src/com.example.broken/main/java");
    Files.createDirectories(source.resolve("com/example/broken"));
    Files.writeString(source.resolve("module-info.java"), "module com.example.broken {}\n");
    Files.writeString(
      source.resolve("com/example/broken/Broken.java"),
      """
      package com.example.broken;

      final class Broken {
        void broken() {
          missing();
        }
      }
      """
    );
    writeEmptyBom(root);

    var outcome = execute("build", root.toString());

    assertThat(outcome.exit()).isEqualTo(1);
    assertThat(outcome.err()).matches("(?s)\\Akalyx: build compile failed \\(exit \\d+\\):\\n.*");
  }

  @Test
  void runReturnsErrorWhenTheWorkspaceCannotBeListed() throws IOException {
    var root = this.tempDir.resolve("sealed-workspace");
    Files.createDirectories(root.resolve("src"));
    writeEmptyBom(root);
    var src = root.resolve("src");
    var permissions = Files.getPosixFilePermissions(src);
    var err = new ByteArrayOutputStream();
    var original = System.err;
    int exit;
    try {
      Files.setPosixFilePermissions(src, PosixFilePermissions.fromString("---------"));
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      exit = Main.execute("build", root.toString());
    } finally {
      System.setErr(original);
      Files.setPosixFilePermissions(src, permissions);
    }

    assertThat(exit).isEqualTo(1);
    assertThat(err.toString(StandardCharsets.UTF_8)).contains("kalyx: could not compile the workspace of ");
  }

  @Test
  void runBuildsTwoModulesWhoseDependentSortsFirst() throws IOException {
    var root = this.tempDir.resolve("jdk-only-siblings");
    writeModule(root, "com.example.dep", List.of("com.example.provider"));
    writeModule(root, "com.example.provider", List.of());
    writeEmptyBom(root);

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
    writeEmptyBom(root);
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
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();
    var originalOut = System.out;
    var originalErr = System.err;
    System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
    int exit;
    try {
      exit = Main.execute(args);
    } finally {
      System.setOut(originalOut);
      System.setErr(originalErr);
    }
    return new Outcome(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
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
    writeEmptyBom(root);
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

  private static void writeEmptyBom(Path root) throws IOException {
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
  }

  private record Outcome(int exit, String out, String err) {}
}
