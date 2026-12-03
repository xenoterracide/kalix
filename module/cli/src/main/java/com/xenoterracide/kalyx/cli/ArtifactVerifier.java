// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The build's zero-trust gate: the project's lock must be readable, and every pinned file must
 * still digest to its pinned sha256 before anything compiles.
 */
public final class ArtifactVerifier {

  private static final Pattern SEGMENT_SEPARATOR = Pattern.compile("\\.");

  private static final String CACHE_APPLICATION = "com.netflix.tools.jig";

  private static final String CACHE_REPOSITORY = "repository/modules";

  private static final String CACHE_FALLBACK = ".cache";

  /** the cache's namespace depth: {@code org.apache.commons.lang3} files live under {@code org/apache}. */
  private static final int NAMESPACE_DEPTH = 2;

  private ArtifactVerifier() {}

  /**
   * Reads the project's lock file, or names the fix.
   *
   * @param lockFile the project's {@code kalyx.lock}
   * @return the parsed lock
   * @throws MissingLockException when the lock file is absent or malformed
   */
  static KalyxLock readLock(Path lockFile) {
    Objects.requireNonNull(lockFile, "lockFile");
    try {
      return KalyxLock.read(lockFile);
    } catch (IllegalArgumentException e) {
      throw new MissingLockException(e);
    }
  }

  /**
   * Re-digests every pinned file in jig's module cache against its pin.
   *
   * @param lock the project's lock
   * @throws IllegalStateException naming the first artifact whose file no longer digests to its
   *         pin
   * @throws UncheckedIOException when a pinned file cannot be read
   */
  static void verify(KalyxLock lock) {
    Objects.requireNonNull(lock, "lock");
    verify(lock, cacheModulesRoot());
  }

  /**
   * Re-digests every pinned file under a module cache root, the seam fixtures drive.
   *
   * <p>A pin's file lives at
   * {@code <modulesRoot>/<module's first two name segments>/<module>/<version>/<module>-<version>.jar}
   * — the layout jig writes, recorded by the spike.</p>
   *
   * @param lock the project's lock
   * @param modulesRoot the module cache root the pins resolve under
   * @throws IllegalStateException naming the first artifact whose file no longer digests to its
   *         pin
   * @throws UncheckedIOException when a pinned file cannot be read
   */
  static void verify(KalyxLock lock, Path modulesRoot) {
    Objects.requireNonNull(lock, "lock");
    Objects.requireNonNull(modulesRoot, "modulesRoot");
    for (var pin : lock.artifacts()) {
      var actual = sha256(artifactFile(modulesRoot, pin));
      if (!actual.equals(pin.sha256())) {
        throw new IllegalStateException(
          "sha256 mismatch for " + gav(pin) + ": pinned " + pin.sha256() + ", actual " + actual
        );
      }
    }
  }

  private static Path artifactFile(Path modulesRoot, LockedArtifact pin) {
    var namespace = Arrays.stream(SEGMENT_SEPARATOR.split(pin.module()))
      .limit(NAMESPACE_DEPTH)
      .map(Path::of)
      .reduce(modulesRoot, Path::resolve);
    return namespace
      .resolve(pin.module())
      .resolve(pin.version())
      .resolve(pin.module() + "-" + pin.version() + ".jar");
  }

  private static Path cacheModulesRoot() {
    var xdg = System.getenv("XDG_CACHE_HOME");
    var cache = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(userHome()).resolve(CACHE_FALLBACK);
    return cache.resolve(CACHE_APPLICATION).resolve(CACHE_REPOSITORY);
  }

  private static String userHome() {
    return Objects.requireNonNull(System.getProperty("user.home"), "no user.home property");
  }

  private static String gav(LockedArtifact pin) {
    return pin.group() + ":" + pin.artifact() + ":" + pin.version();
  }

  private static String sha256(Path file) {
    var digest = newDigest();
    try (var input = Files.newInputStream(file)) {
      digest.update(input.readAllBytes());
    } catch (IOException e) {
      throw new UncheckedIOException("could not digest " + file, e);
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  private static MessageDigest newDigest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("no SHA-256 on this JVM", e);
    }
  }

  /**
   * The project's lock file is absent or malformed: the fix is to run {@code lock}.
   */
  public static final class MissingLockException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    private static final String MESSAGE = "kalyx.lock missing or unreadable; run lock";

    MissingLockException(Throwable cause) {
      super(MESSAGE, cause);
    }
  }
}
