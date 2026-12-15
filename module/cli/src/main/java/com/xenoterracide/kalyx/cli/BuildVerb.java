// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.JigCache;
import com.xenoterracide.kalyx.lock.JigTool;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.Resolver;
import com.xenoterracide.kalyx.lock.Workspace;
import java.nio.file.Path;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The build verb's engine: it verifies the project's lock, resolves its closure, and compiles
 * every module.
 *
 * <p>An instance is one invocation: the input is immutable from construction, and every failure
 * is a {@link RuntimeException} for the one CLI boundary to report.</p>
 */
final class BuildVerb {

  private static final String LOCK_FILE = "kalyx.lock";

  private static final Logger LOG = LogManager.getLogger();

  private final Path root;

  private final JigTool jig;

  /**
   * Binds the verb to a project root and jig.
   *
   * @param root the project root, the verb's one input
   * @param jig the engine's jig tool
   */
  BuildVerb(Path root, JigTool jig) {
    this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Builds the project: the lock is verified against its pinned files, jig resolves the
   * closure's argfile, and each module's sources compile by direct listing into
   * {@code <root>/out/<module>/classes}.
   *
   * @throws IllegalStateException when the project cannot be built
   * @throws java.io.UncheckedIOException when the workspace cannot be walked
   */
  void execute() {
    LOG.info("building {}", this.root);
    var lock = LockVerifier.readLock(this.root.resolve(LOCK_FILE));
    new LockVerifier(JigCache.atUserDefault()).verify(lock);
    this.build(lock);
  }

  private void build(KalyxLock lock) {
    try (var resolution = new Resolver(this.jig).resolve(lock.artifacts())) {
      new Workspace(this.root).compileAll(resolution);
    }
  }
}
