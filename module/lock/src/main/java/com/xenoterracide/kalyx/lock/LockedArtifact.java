// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.util.Objects;

/**
 * One pinned artifact in a {@code kalyx.lock}.
 *
 * @param scope the suite scope the pin serves: the generator writes {@code product}, the suite
 *        filters its reads on it
 * @param module the JPMS module name the pin provides
 * @param group the Maven group ID
 * @param artifact the Maven artifact ID
 * @param version the pinned version
 * @param sha256 the artifact's SHA-256, lowercase hex
 * @param keyId the PGP key ID that signed the artifact, empty when unsigned
 * @param advisory the artifact's advisory state
 */
public record LockedArtifact(
  String scope,
  String module,
  String group,
  String artifact,
  String version,
  String sha256,
  String keyId,
  AdvisoryState advisory
) {
  /**
   * Validates the components.
   *
   * @param scope the suite scope the pin serves: the generator writes {@code product}, the suite
   *        filters its reads on it
   * @param module the JPMS module name
   * @param group the Maven group ID
   * @param artifact the Maven artifact ID
   * @param version the pinned version
   * @param sha256 the lowercase hex SHA-256
   * @param keyId the signing key ID, empty when unsigned
   * @param advisory the advisory state
   */
  public LockedArtifact {
    Objects.requireNonNull(scope, "scope");
    Objects.requireNonNull(module, "module");
    Objects.requireNonNull(group, "group");
    Objects.requireNonNull(artifact, "artifact");
    Objects.requireNonNull(version, "version");
    Objects.requireNonNull(sha256, "sha256");
    Objects.requireNonNull(keyId, "keyId");
    Objects.requireNonNull(advisory, "advisory");
  }
}
