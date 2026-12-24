// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

import org.jspecify.annotations.NullMarked;

/**
 * Kalyx configuration module.
 */
@NullMarked module com.xenoterracide.kalyx.config {
  requires static org.jspecify;

  exports com.xenoterracide.kalyx.config;
}
