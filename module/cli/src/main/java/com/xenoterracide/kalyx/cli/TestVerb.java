// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.JigCache;
import com.xenoterracide.kalyx.lock.JigTool;
import com.xenoterracide.kalyx.lock.Resolver;
import com.xenoterracide.kalyx.lock.Workspace;
import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The test verb's engine: it verifies the project's lock and runs each workspace module's
 * whitebox suite. The suite's untrusted code never runs in the engine's own JVM.
 *
 * <p>An instance is one invocation: the inputs are immutable from construction, and every
 * failure is a {@link RuntimeException} for the one CLI boundary to report.</p>
 */
final class TestVerb {

  /** how long a suite's fork may run before the parent kills it, absent a seam override. */
  static final Duration DEFAULT_FORK_TIMEOUT = Duration.ofMinutes(10);

  private static final String LOCK_FILE = "kalyx.lock";

  private static final Logger LOG = LogManager.getLogger();

  private final Path root;

  private final JigTool jig;

  private final Duration forkTimeout;

  /**
   * Binds the verb to a project root and the default bound on each suite fork's lifetime.
   *
   * @param root the project root, the verb's one input
   * @param jig the engine's jig tool
   */
  TestVerb(Path root, JigTool jig) {
    this(root, jig, DEFAULT_FORK_TIMEOUT);
  }

  /**
   * Binds the verb to a project root under a bound on each suite fork: a fork that does not
   * exit within the bound is killed and fails the verb in one line, so untrusted suite code
   * can never wedge the parent. The bound is a seam the integration tests drive, not a CLI
   * flag.
   *
   * @param root the project root, the verb's one input
   * @param jig the engine's jig tool
   * @param forkTimeout the bound on each suite fork's lifetime, must be positive
   * @throws IllegalArgumentException when the bound is null, zero, or negative
   */
  TestVerb(Path root, JigTool jig, Duration forkTimeout) {
    this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    this.jig = Objects.requireNonNull(jig, "jig");
    this.forkTimeout = ObjectTools.illegalArgumentNull(forkTimeout, "forkTimeout");
    if (forkTimeout.isZero() || forkTimeout.isNegative()) {
      throw new IllegalArgumentException("forkTimeout must be positive: " + forkTimeout);
    }
  }

  /**
   * Tests the project: the lock is verified against its pinned files, each module's built
   * descriptor is re-read, its suite is patch-compiled in-process, and a forked JVM runs the
   * suite's tests.
   *
   * @throws IllegalStateException when the project cannot be tested
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  void execute() {
    LOG.info("testing {}", this.root);
    var lock = LockVerifier.readLock(this.root.resolve(LOCK_FILE));
    new LockVerifier(JigCache.atUserDefault()).verify(lock);
    var workspace = new Workspace(this.root);
    try (var resolution = new Resolver(this.jig).resolve(lock.artifacts())) {
      var dirs = workspace.scanDirs("test");
      for (var dir : dirs) {
        Suite.defaultFor(dir, workspace.builtFacts(dir), lock).run(
          workspace,
          dir,
          resolution,
          workspace.compiledSiblings(dirs, dir),
          this.forkTimeout
        );
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not test the workspace of " + this.root, e);
    }
  }
}
