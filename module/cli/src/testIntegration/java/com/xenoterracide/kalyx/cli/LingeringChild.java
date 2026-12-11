// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.io.IOException;
import java.util.List;

/**
 * The fork tests' lingering descendant: spawns a bounded sleeper that inherits the JVM's own
 * output pipe, then exits — the pipe stays open after the JVM's death, held by a process the
 * fork cannot reap, and the sleeper reaps itself.
 */
final class LingeringChild {

  private LingeringChild() {}

  // CHECKSTYLE.OFF: UncommentedMain
  // the fork tests need a descendant that outlives its JVM: this class exists to be run, not debugged
  public static void main(String[] args) throws IOException {
    new ProcessBuilder(List.of("sleep", args[0])).inheritIO().start();
  }
  // CHECKSTYLE.ON: UncommentedMain
}
