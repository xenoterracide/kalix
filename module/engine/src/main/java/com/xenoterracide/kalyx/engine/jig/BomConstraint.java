// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One version constraint of a BOM's {@code dependencyManagement} section.
 *
 * @param group the Maven group ID
 * @param artifact the Maven artifact ID
 * @param version the version the BOM pins
 * @param moduleName the JPMS module name the BOM declares, or null when the BOM declares none and
 *        jig maps the coordinate to a module
 */
public record BomConstraint(String group, String artifact, String version, @Nullable String moduleName) {
  /**
   * Validates the components.
   *
   * @param group the Maven group ID
   * @param artifact the Maven artifact ID
   * @param version the version the BOM pins
   * @param moduleName the declared JPMS module name, null when the BOM declares none
   */
  public BomConstraint {
    Objects.requireNonNull(group, "group");
    Objects.requireNonNull(artifact, "artifact");
    Objects.requireNonNull(version, "version");
  }

  /**
   * Creates a constraint without a declared module name; jig maps the coordinate.
   *
   * @param group the Maven group ID
   * @param artifact the Maven artifact ID
   * @param version the version the BOM pins
   */
  public BomConstraint(String group, String artifact, String version) {
    this(group, artifact, version, null);
  }
}
