// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.IOException;
import java.util.Properties;
import picocli.CommandLine.IVersionProvider;

/** The version the run binary reports: the build's own version, filtered into the module. */
final class VersionProvider implements IVersionProvider {

  private static final String VERSION_RESOURCE = "/kalyx.properties";

  /**
   * Reads the build's version from the filtered resource.
   *
   * @return the one version line the process prints
   * @throws IOException when the resource cannot be read
   * @throws IllegalStateException when the resource or its version is missing
   */
  @Override
  public String[] getVersion() throws IOException {
    var stream = ObjectTools.illegalStateNull(
      VersionProvider.class.getResourceAsStream(VERSION_RESOURCE),
      "kalyx.properties missing from the cli module"
    );
    try (stream) {
      var properties = new Properties();
      properties.load(stream);
      var version = ObjectTools.illegalStateNull(properties.getProperty("version"), "kalyx.properties has no version");
      return new String[] { version };
    }
  }
}
