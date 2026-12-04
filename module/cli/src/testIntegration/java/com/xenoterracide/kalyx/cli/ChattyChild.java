// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

/**
 * The fork tests' chatty child: floods its output, then fails — the fork's failure message must
 * carry the whole drain, so the sentinel proves the drain finished first.
 */
final class ChattyChild {

  /** the child's last line: the fork's failure message must still carry it. */
  static final String SENTINEL = "kalyx fork test sentinel";

  private ChattyChild() {}

  // CHECKSTYLE.OFF: UncommentedMain
  // the fork tests need a child that floods then fails: this class exists to be run
  public static void main(String[] args) {
    for (var i = 0; i < 100_000; i++) {
      System.out.println("kalyx fork test output line " + i);
    }
    System.out.println(SENTINEL);
    System.exit(1);
  }
  // CHECKSTYLE.ON: UncommentedMain
}
