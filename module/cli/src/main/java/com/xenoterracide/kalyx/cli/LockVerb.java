// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.LockGenerator;
import java.nio.file.Path;
import java.util.Objects;

/**
 * The lock verb's engine: it generates a project's lock from its BOM and writes it at the root.
 *
 * <p>An instance is one invocation: the input is immutable from construction, and every failure
 * is a {@link RuntimeException} for the one CLI boundary to report.</p>
 */
final class LockVerb {

  private static final String BOM_POM = ".config/klx/pom.xml";

  private static final String LOCK_FILE = "kalyx.lock";

  private final Path root;

  /**
   * Binds the verb to a project root.
   *
   * @param root the project root, the verb's one input
   */
  LockVerb(Path root) {
    this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
  }

  /**
   * Locks the project: the BOM at {@code <root>/.config/klx/pom.xml} pins the closure, and the
   * lock lands at {@code <root>/kalyx.lock}.
   *
   * @throws IllegalStateException when the project cannot be locked
   * @throws java.io.UncheckedIOException when the lock cannot be written
   */
  void execute() {
    var lock = new LockGenerator().generate(this.root, this.root.resolve(BOM_POM));
    lock.write(this.root.resolve(LOCK_FILE));
  }
}
