// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceCleanupTest {

  @TempDir
  private Path tempDir;

  @Test
  void readSurvivesDescriptorCleanupFailure() throws Exception {
    var root = this.writeModule("com.example.app");

    var cleanup = new CleanupFailure(new IOException("cleanup failed"));
    var modules = new Workspace(root, List.of(), cleanup).read(List.of(), "read");

    assertThat(modules)
      .singleElement()
      .satisfies(descriptor -> assertThat(descriptor.facts().module()).isEqualTo("com.example.app"));
  }

  @Test
  void readSurvivesUncheckedDescriptorCleanupFailure() throws Exception {
    var root = this.writeModule("com.example.app");
    var failure = new UncheckedIOException("cleanup failed", new IOException("walk failed"));

    var modules = new Workspace(root, List.of(), new UncheckedCleanupFailure(failure)).read(List.of(), "read");

    assertThat(modules)
      .singleElement()
      .satisfies(descriptor -> assertThat(descriptor.facts().module()).isEqualTo("com.example.app"));
  }

  @Test
  void readReportsThePrimaryFailureWhenCleanupAlsoFails() throws Exception {
    var root = this.writeBrokenModule("com.example.app");
    var failure = new UncheckedIOException("cleanup failed", new IOException("walk failed"));

    var workspace = new Workspace(root, List.of(), new UncheckedCleanupFailure(failure));
    assertThatThrownBy(() -> workspace.read(List.of(), "read"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("descriptor compile failed");
  }

  private Path writeModule(String module) throws IOException {
    var source = this.tempDir.resolve(module).resolve("src/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), "module " + module + " {\n}\n");
    return this.tempDir;
  }

  private Path writeBrokenModule(String module) throws IOException {
    var source = this.tempDir.resolve(module).resolve("src/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), "module " + module + " {\n  requires 1abc;\n}\n");
    return this.tempDir;
  }

  private static final class CleanupFailure implements Workspace.CleanupOperations {

    private final IOException failure;

    private CleanupFailure(IOException failure) {
      this.failure = failure;
    }

    @Override
    public void deleteRecursively(Path root) throws IOException {
      throw this.failure;
    }
  }

  private static final class UncheckedCleanupFailure implements Workspace.CleanupOperations {

    private final UncheckedIOException failure;

    private UncheckedCleanupFailure(UncheckedIOException failure) {
      this.failure = failure;
    }

    @Override
    public void deleteRecursively(Path root) {
      throw this.failure;
    }
  }
}
