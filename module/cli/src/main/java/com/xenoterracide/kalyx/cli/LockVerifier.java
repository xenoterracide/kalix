// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.DigestTools;
import com.xenoterracide.kalyx.lock.JigCache;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import java.nio.file.Path;
import java.util.Objects;

/**
 * The build's zero-trust gate: the project's lock must be readable, and every pinned file must
 * still digest to its pinned sha256 before anything compiles.
 */
final class LockVerifier {

  private final JigCache cache;

  /**
   * Binds the verifier to jig's cache.
   *
   * @param cache the cache holding the pinned artifacts
   */
  LockVerifier(JigCache cache) {
    this.cache = Objects.requireNonNull(cache, "cache");
  }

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
   * @throws java.io.UncheckedIOException when a pinned file cannot be read
   */
  void verify(KalyxLock lock) {
    Objects.requireNonNull(lock, "lock");
    for (var pin : lock.artifacts()) {
      var actual = DigestTools.sha256(this.cache.artifactFile(pin));
      if (!actual.equals(pin.sha256())) {
        throw new IllegalStateException(
          "sha256 mismatch for " + gav(pin) + ": pinned " + pin.sha256() + ", actual " + actual
        );
      }
    }
  }

  private static String gav(LockedArtifact pin) {
    return pin.group() + ":" + pin.artifact() + ":" + pin.version();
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
