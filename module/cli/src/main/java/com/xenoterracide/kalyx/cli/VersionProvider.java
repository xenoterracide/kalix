// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import picocli.CommandLine.IVersionProvider;

/** The version the run binary reports: the build's own version, filtered into the module. */
final class VersionProvider implements IVersionProvider {

  private static final String VERSION_RESOURCE = "/kalyx.version";

  /**
   * Reads the build's version from the filtered resource.
   *
   * @return the one version line the process prints
   * @throws IOException when the resource cannot be read
   * @throws IllegalStateException when the resource is missing or empty
   */
  @Override
  public String[] getVersion() throws IOException {
    var stream = ObjectTools.illegalStateNull(
      VersionProvider.class.getResourceAsStream(VERSION_RESOURCE),
      "kalyx.version missing from the cli module"
    );
    try (stream) {
      var version = new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
      if (version.isEmpty()) {
        throw new IllegalStateException("kalyx.version is empty");
      }
      return new String[] { version };
    }
  }
}
