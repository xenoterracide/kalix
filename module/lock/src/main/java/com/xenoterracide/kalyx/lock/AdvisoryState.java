// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

/**
 * The advisory state of a pinned artifact.
 */
public enum AdvisoryState {
  /**
   * The artifact has no advisory, or every advisory it has is satisfied.
   */
  OK,

  /**
   * The artifact has an advisory the project chose to ignore.
   */
  IGNORED,

  /**
   * The artifact's advisory blocks the pin outright.
   */
  BLOCKED,
}
