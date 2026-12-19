// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.util.Objects;

/**
 * One version constraint of a BOM's {@code dependencyManagement} section.
 *
 * @param group the Maven group ID
 * @param artifact the Maven artifact ID
 * @param version the version the BOM pins
 */
public record BomConstraint(String group, String artifact, String version) {
  /**
   * Validates the components.
   *
   * @param group the Maven group ID
   * @param artifact the Maven artifact ID
   * @param version the version the BOM pins
   */
  public BomConstraint {
    Objects.requireNonNull(group, "group");
    Objects.requireNonNull(artifact, "artifact");
    Objects.requireNonNull(version, "version");
  }
}
