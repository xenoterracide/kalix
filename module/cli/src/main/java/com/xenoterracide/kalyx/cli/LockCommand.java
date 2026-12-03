// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.LockGenerator;
import java.nio.file.Path;

/**
 * The lock verb: generates a project's lock from its BOM and writes it at the project root.
 */
public final class LockCommand {

  private static final String BOM_POM = ".config/klx/pom.xml";

  private static final String LOCK_FILE = "kalyx.lock";

  private LockCommand() {}

  /**
   * Locks the project rooted at {@code args[1]}: the BOM at
   * {@code <projectRoot>/.config/klx/pom.xml} pins the closure, and the lock lands at
   * {@code <projectRoot>/kalyx.lock}.
   *
   * @param args the verb's arguments: {@code args[1]} is the project root
   * @return the exit status: {@link ExitCode#OK} when the lock was written, or {@link ExitCode#ERROR}
   *         after one printed line when the project cannot be locked
   */
  // catching any runtime failure is the CLI boundary's job: one printed line per error
  @SuppressWarnings("checkstyle:illegalcatch")
  static int run(String[] args) {
    try {
      var root = Path.of(args[1]).toAbsolutePath().normalize();
      var lock = new LockGenerator().generate(root, root.resolve(BOM_POM));
      lock.write(root.resolve(LOCK_FILE));
      return ExitCode.OK.value();
    } catch (RuntimeException e) {
      System.err.println("kalyx: " + e.getMessage());
      return ExitCode.ERROR.value();
    }
  }
}
