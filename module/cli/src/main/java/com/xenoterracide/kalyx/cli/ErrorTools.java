// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.util.Objects;

/**
 * The CLI boundary's failure shape: one printed line, never {@code kalyx: null}.
 */
final class ErrorTools {

  private ErrorTools() {}

  /**
   * Shapes the boundary's one failure line.
   *
   * @param e the failure a verb caught at its boundary
   * @return the line: {@code kalyx: } then the failure's message, or the failure's class name
   *         when its message is null
   */
  static String line(RuntimeException e) {
    return "kalyx: " + Objects.toString(e.getMessage(), e.getClass().getSimpleName());
  }

  /**
   * Prints the failure line and names the exit status.
   *
   * @param e the failure a verb caught at its boundary
   * @return the exit status after the printed line: {@link ExitCode#ERROR}'s value
   */
  static int report(RuntimeException e) {
    System.err.println(line(e));
    return ExitCode.ERROR.value();
  }
}
