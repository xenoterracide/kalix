// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The contents of a {@code kalyx.lock} file: every artifact the project pins.
 *
 * @param artifacts the pinned artifacts, one entry per scope and module
 */
public record KalyxLock(List<LockedArtifact> artifacts) {
  private static final ObjectMapper MAPPER = new ObjectMapper().enable(
    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES
  );

  /**
   * Stores a defensive, unmodifiable copy of the artifacts.
   *
   * @param artifacts the pinned artifacts
   */
  public KalyxLock(List<LockedArtifact> artifacts) {
    this.artifacts = List.copyOf(Objects.requireNonNull(artifacts, "artifacts"));
  }

  /**
   * Reads a {@code kalyx.lock} file.
   *
   * @param file the lock file
   * @return the parsed lock
   * @throws IllegalArgumentException if the file is missing, malformed, or contains unknown keys
   */
  public static KalyxLock read(Path file) {
    Objects.requireNonNull(file, "file");
    try {
      return MAPPER.readValue(Files.readString(file, StandardCharsets.UTF_8), KalyxLock.class);
    } catch (IOException e) {
      throw new IllegalArgumentException("could not read lock file: " + file, e);
    }
  }

  /**
   * Writes this lock as pretty JSON ending in a newline.
   *
   * @param file the destination file
   * @throws UncheckedIOException if the file cannot be written
   */
  public void write(Path file) {
    Objects.requireNonNull(file, "file");
    try {
      var json = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(this);
      Files.writeString(file, json + "\n", StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("could not write lock file: " + file, e);
    }
  }

  /**
   * Finds the pin for a module within one scope.
   *
   * @param scope the suite scope to look in
   * @param module the JPMS module name to look for
   * @return the pin, or empty when the scope has no pin for the module
   */
  public Optional<LockedArtifact> find(String scope, String module) {
    Objects.requireNonNull(scope, "scope");
    Objects.requireNonNull(module, "module");
    return this.artifacts
      .stream()
      .filter(pin -> pin.scope().equals(scope) && pin.module().equals(module))
      .findFirst();
  }
}
