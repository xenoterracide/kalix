// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** A compilation output directory staged beside its last-good destination. */
public final class StagedCompileOutput implements AutoCloseable {

  private static final String PREVIOUS = "previous";

  private static final String STAGING_SUFFIX = ".staging-";

  private static final String BACKUP_SUFFIX = ".backup-";

  private final Logger log = LogManager.getLogger(this.getClass());

  private final Path destination;

  private final Path directory;

  private final BackupOperations backupOperations;

  private StagedCompileOutput(Path destination, Path directory) {
    this(destination, directory, new BackupOperations());
  }

  StagedCompileOutput(Path destination, Path directory, BackupOperations backupOperations) {
    this.destination = destination;
    this.directory = directory;
    this.backupOperations = backupOperations;
  }

  /**
   * Creates an empty staging directory beside the destination on the same file store.
   *
   * @param destination the output directory to replace on commit
   * @return the staged output transaction
   * @throws IOException when the parent or staging directory cannot be created
   */
  public static StagedCompileOutput beside(Path destination) throws IOException {
    Objects.requireNonNull(destination, "destination");
    var target = destination.toAbsolutePath().normalize();
    var name = Objects.requireNonNull(target.getFileName(), "destination must have a file name").toString();
    var parent = Objects.requireNonNull(target.getParent(), "destination must have a parent");
    Files.createDirectories(parent);
    return new StagedCompileOutput(target, Files.createTempDirectory(parent, name + STAGING_SUFFIX));
  }

  /**
   * Returns the empty directory into which javac writes.
   *
   * @return the staging directory
   */
  public Path directory() {
    return this.directory;
  }

  /**
   * Replaces the destination with staging, restoring last-good output if replacement fails.
   * Replacement success is the commit point. Later backup cleanup is best-effort: a cleanup
   * failure keeps new output and any remaining old backup bytes, which are never restored.
   *
   * @throws IOException when backup, replacement, or rollback fails
   */
  public void commit() throws IOException {
    var backup = this.backupDestination();
    try {
      Files.move(this.directory, this.destination, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException | UncheckedIOException | UnsupportedOperationException | SecurityException e) {
      this.restore(backup, e);
      throw e;
    }
    if (backup.isPresent()) {
      var directory = backup.orElseThrow();
      try {
        this.backupOperations.deleteRecursively(directory);
      } catch (IOException | UncheckedIOException | UnsupportedOperationException | SecurityException e) {
        this.log.warn("could not delete committed output backup {}; retaining remaining old bytes", directory, e);
      }
    }
  }

  /**
   * Deletes only staging; try-with-resources suppresses this failure under a javac failure.
   *
   * @throws IOException when staging cannot be deleted
   */
  @Override
  public void close() throws IOException {
    if (Files.exists(this.directory, LinkOption.NOFOLLOW_LINKS)) {
      deleteRecursively(this.directory);
    }
  }

  private Optional<Path> backupDestination() throws IOException {
    if (!Files.exists(this.destination, LinkOption.NOFOLLOW_LINKS)) {
      return Optional.empty();
    }
    var name = Objects.requireNonNull(this.destination.getFileName(), "destination must have a file name").toString();
    var parent = Objects.requireNonNull(this.destination.getParent(), "destination must have a parent");
    var backup = Files.createTempDirectory(parent, name + BACKUP_SUFFIX);
    try {
      this.backupOperations.move(this.destination, backup.resolve(PREVIOUS));
    } catch (IOException | UncheckedIOException | UnsupportedOperationException | SecurityException e) {
      try {
        // non-empty containers retain previous; only the empty container is removable
        Files.delete(backup);
      } catch (IOException | UncheckedIOException | UnsupportedOperationException | SecurityException cleanupFailure) {
        e.addSuppressed(cleanupFailure);
      }
      throw e;
    }
    return Optional.of(backup);
  }

  private void restore(Optional<Path> backup, Exception primary) {
    if (backup.isPresent()) {
      var directory = backup.orElseThrow();
      try {
        Files.move(directory.resolve(PREVIOUS), this.destination, StandardCopyOption.ATOMIC_MOVE);
        deleteRecursively(directory);
      } catch (IOException | UncheckedIOException | UnsupportedOperationException | SecurityException e) {
        primary.addSuppressed(e);
      }
    }
  }

  private static void deleteRecursively(Path root) throws IOException {
    try (var files = Files.walk(root)) {
      for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }

  static class BackupOperations {

    void move(Path source, Path target) throws IOException {
      Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
    }

    void deleteRecursively(Path root) throws IOException {
      StagedCompileOutput.deleteRecursively(root);
    }
  }
}
