// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

/**
 * The run binary's exit codes.
 */
public enum ExitCode {
  /**
   * The verb completed.
   */
  OK(0),

  /**
   * The verb failed; one line naming the failure was printed.
   */
  ERROR(1),

  /**
   * The invocation was wrong; usage was printed.
   */
  USAGE(2),

  /**
   * Reserved for future verbs: no shipped verb exits with it.
   */
  NOT_IMPLEMENTED(3);

  private final int value;

  ExitCode(int value) {
    this.value = value;
  }

  /**
   * The status the process exits with.
   *
   * @return the exit code's numeric value
   */
  public int value() {
    return this.value;
  }
}
