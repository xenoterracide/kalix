// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;

/**
 * Reads the version constraints of a pom.xml's {@code dependencyManagement} section, ignoring the rest of the POM.
 */
public final class BomReader {

  private BomReader() {}

  /**
   * Reads every managed entry of the pom.xml as a constraint.
   *
   * @param pomXml the BOM pom.xml to read
   * @return the managed constraints, empty when the file has no {@code dependencyManagement} section
   * @throws IllegalArgumentException if the file is missing or malformed, or a managed entry
   *         has no {@code <version>}
   */
  public static List<BomConstraint> read(Path pomXml) {
    Objects.requireNonNull(pomXml, "pomXml");
    try (Reader reader = Files.newBufferedReader(pomXml, StandardCharsets.UTF_8)) {
      var model = new MavenXpp3Reader().read(reader);
      var management = model.getDependencyManagement();
      if (management == null) {
        return List.of();
      }
      return management
        .getDependencies()
        .stream()
        .map(dep -> {
          if (dep.getVersion() == null) {
            throw new IllegalArgumentException(
              "managed entry " + dep.getGroupId() + ":" + dep.getArtifactId() + " in " + pomXml + " has no <version>"
            );
          }
          return new BomConstraint(dep.getGroupId(), dep.getArtifactId(), dep.getVersion());
        })
        .toList();
    } catch (IOException | XmlPullParserException e) {
      throw new IllegalArgumentException("could not read BOM: " + pomXml, e);
    }
  }
}
