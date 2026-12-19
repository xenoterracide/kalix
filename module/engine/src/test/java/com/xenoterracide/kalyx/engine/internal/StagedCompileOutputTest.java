// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StagedCompileOutputTest {

  @TempDir
  private Path tempDir;

  @Test
  void commitCreatesAnAbsentDestination() throws IOException {
    var destination = this.tempDir.resolve("classes");

    try (var output = StagedCompileOutput.beside(destination)) {
      assertThat(output.directory().getParent()).isEqualTo(this.tempDir);
      assertThat(Files.getFileStore(output.directory())).isEqualTo(Files.getFileStore(this.tempDir));
      Files.write(output.directory().resolve("New.class"), new byte[] { 1, 2, 3 });
      output.commit();
      assertThat(output.directory()).doesNotExist();
    }

    assertThat(Files.readAllBytes(destination.resolve("New.class"))).isEqualTo(new byte[] { 1, 2, 3 });
    assertOnlyDestinationRemains(destination);
  }

  @Test
  void commitReplacesAnExistingDestination() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    Files.write(destination.resolve("Stale.class"), new byte[] { 4, 5, 6 });

    try (var output = StagedCompileOutput.beside(destination)) {
      Files.write(output.directory().resolve("New.class"), new byte[] { 1, 2, 3 });
      output.commit();
    }

    assertThat(destination.resolve("Stale.class")).doesNotExist();
    assertThat(Files.readAllBytes(destination.resolve("New.class"))).isEqualTo(new byte[] { 1, 2, 3 });
    assertOnlyDestinationRemains(destination);
  }

  @Test
  void closeWithoutCommitPreservesDestinationAndDeletesStaging() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    var lastGood = destination.resolve("LastGood.class");
    var before = new byte[] { 4, 5, 6 };
    Files.write(lastGood, before);
    var output = StagedCompileOutput.beside(destination);
    var staging = output.directory();
    Files.write(staging.resolve("Partial.class"), new byte[] { 1, 2, 3 });

    output.close();

    assertThat(staging).doesNotExist();
    assertThat(destination.resolve("Partial.class")).doesNotExist();
    assertThat(Files.readAllBytes(lastGood)).isEqualTo(before);
    assertOnlyDestinationRemains(destination);
  }

  @Test
  void commitRestoresDestinationWhenReplacementFails() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    var lastGood = destination.resolve("LastGood.class");
    var before = new byte[] { 4, 5, 6 };
    Files.write(lastGood, before);

    try (var output = StagedCompileOutput.beside(destination)) {
      Files.delete(output.directory());
      assertThatThrownBy(output::commit).isInstanceOf(IOException.class);
    }

    assertThat(Files.readAllBytes(lastGood)).isEqualTo(before);
    assertOnlyDestinationRemains(destination);
  }

  @Test
  void commitKeepsNewDestinationAndOldBackupWhenBackupCleanupFails() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    var before = new byte[] { 4, 5, 6 };
    Files.write(destination.resolve("LastGood.class"), before);
    var operations = new BackupCleanupFailure(new IOException("injected cleanup failure"));
    var staging = Files.createTempDirectory(this.tempDir, "classes.staging-");
    var after = new byte[] { 1, 2, 3 };
    Files.write(staging.resolve("New.class"), after);

    try (var output = new StagedCompileOutput(destination, staging, operations)) {
      assertThatCode(output::commit).doesNotThrowAnyException();
    }

    assertThat(destination.resolve("New.class")).hasBinaryContent(after);
    assertThat(destination.resolve("LastGood.class")).doesNotExist();
    assertThat(staging).doesNotExist();
    try (var files = Files.list(this.tempDir)) {
      assertThat(files.toList())
        .filteredOn(Files::isDirectory)
        .anySatisfy(backup -> assertThat(backup.resolve("previous/LastGood.class")).hasBinaryContent(before));
    }
  }

  @Test
  void commitDeletesEmptyBackupWhenBackupMoveFails() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    var lastGood = destination.resolve("LastGood.class");
    var before = new byte[] { 4, 5, 6 };
    Files.write(lastGood, before);
    var failure = new AtomicMoveNotSupportedException(destination.toString(), "previous", "injected");
    var operations = new BackupMoveFailure(failure, false);
    var staging = Files.createTempDirectory(this.tempDir, "classes.staging-");
    Files.write(staging.resolve("Partial.class"), new byte[] { 1, 2, 3 });

    try (var output = new StagedCompileOutput(destination, staging, operations)) {
      assertThatThrownBy(output::commit).isSameAs(failure);
    }

    assertThat(staging).doesNotExist();
    assertThat(Files.readAllBytes(lastGood)).isEqualTo(before);
    assertOnlyDestinationRemains(destination);
  }

  @Test
  void commitRetainsPopulatedBackupAndSuppressesCleanupFailure() throws IOException {
    var destination = this.tempDir.resolve("classes");
    Files.createDirectories(destination);
    var before = new byte[] { 4, 5, 6 };
    Files.write(destination.resolve("LastGood.class"), before);
    var failure = new AtomicMoveNotSupportedException(destination.toString(), "previous", "injected");
    var operations = new BackupMoveFailure(failure, true);
    var staging = Files.createTempDirectory(this.tempDir, "classes.staging-");

    try (var output = new StagedCompileOutput(destination, staging, operations)) {
      assertThatThrownBy(output::commit)
        .isSameAs(failure)
        .satisfies(e -> assertThat(e.getSuppressed()).singleElement().isInstanceOf(IOException.class));
    }

    assertThat(destination).doesNotExist();
    assertThat(staging).doesNotExist();
    try (var files = Files.list(this.tempDir)) {
      assertThat(files.toList())
        .singleElement()
        .satisfies(backup -> assertThat(backup.resolve("previous/LastGood.class")).hasBinaryContent(before));
    }
  }

  private void assertOnlyDestinationRemains(Path destination) throws IOException {
    try (var files = Files.list(this.tempDir)) {
      assertThat(files.toList()).containsExactly(destination);
    }
  }

  private static final class BackupCleanupFailure extends StagedCompileOutput.BackupOperations {

    private final IOException failure;

    private BackupCleanupFailure(IOException failure) {
      this.failure = failure;
    }

    @Override
    void deleteRecursively(Path root) throws IOException {
      throw this.failure;
    }
  }

  private static final class BackupMoveFailure extends StagedCompileOutput.BackupOperations {

    private final IOException failure;

    private final boolean moveBeforeFailure;

    private BackupMoveFailure(IOException failure, boolean moveBeforeFailure) {
      this.failure = failure;
      this.moveBeforeFailure = moveBeforeFailure;
    }

    @Override
    void move(Path source, Path target) throws IOException {
      if (this.moveBeforeFailure) {
        super.move(source, target);
      }
      throw this.failure;
    }
  }
}
