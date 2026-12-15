// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.Reader;
import java.lang.module.ModuleFinder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;

/** A pom.xml's {@code dependencyManagement} constraints. */
public final class Bom {

  private static final String GAV_SEPARATOR = ":";

  private final List<BomConstraint> constraints;

  private Bom(List<BomConstraint> constraints) {
    this.constraints = List.copyOf(constraints);
  }

  /**
   * Reads every managed entry of the pom.xml as a constraint.
   *
   * @param pomXml the BOM pom.xml to read
   * @return the BOM, empty when the file has no {@code dependencyManagement} section
   * @throws IllegalArgumentException if the file is missing or malformed, or a managed entry
   *         has no {@code <version>}
   */
  public static Bom read(Path pomXml) {
    Objects.requireNonNull(pomXml, "pomXml");
    try (Reader reader = Files.newBufferedReader(pomXml, StandardCharsets.UTF_8)) {
      var management = new MavenXpp3Reader().read(reader).getDependencyManagement();
      if (management == null) {
        return new Bom(List.of());
      }
      return new Bom(
        management
          .getDependencies()
          .stream()
          .map(dep -> constraint(dep, pomXml))
          .toList()
      );
    } catch (IOException | XmlPullParserException e) {
      throw new IllegalArgumentException("could not read BOM: " + pomXml, e);
    }
  }

  private static BomConstraint constraint(Dependency dep, Path pomXml) {
    if (dep.getVersion() == null) {
      throw new IllegalArgumentException(
        "managed entry " +
          dep.getGroupId() +
          GAV_SEPARATOR +
          dep.getArtifactId() +
          " in " +
          pomXml +
          " has no <version>"
      );
    }
    return new BomConstraint(dep.getGroupId(), dep.getArtifactId(), dep.getVersion());
  }

  /**
   * Returns the managed constraints in their POM order.
   *
   * @return the managed constraints
   */
  public List<BomConstraint> constraints() {
    return this.constraints;
  }

  /**
   * Maps every constraint to the module jig names for its coordinates.
   *
   * @param jig the engine's jig tool
   * @return the constraints keyed by module, in constraint order
   * @throws IllegalStateException when jig cannot map an entry or two entries map to one module
   */
  public Map<String, BomConstraint> pins(JigTool jig) {
    var pins = new LinkedHashMap<String, BomConstraint>();
    for (var constraint : this.constraints) {
      var module = jig
        .lookupModule(constraint.group(), constraint.artifact(), constraint.version())
        .orElseThrow(() -> new IllegalStateException("jig could not map " + gav(constraint) + " to a module"));
      if (pins.putIfAbsent(module, constraint) != null) {
        throw new IllegalStateException("the BOM maps two entries to module " + module);
      }
    }
    return pins;
  }

  /**
   * Fails naming every module a descriptor requires that neither the BOM, the JDK, nor the
   * workspace provides.
   *
   * <p>The BOM constrains external artifacts; JDK system modules carry no GAV and are satisfied
   * by the toolchain, and a required workspace module is satisfied by the workspace itself: the
   * descriptors compile together, so the workspace provides it and it carries no GAV to
   * constrain.</p>
   *
   * @param descriptors the workspace's descriptor facts
   * @param gavs the modules the BOM pins, module name to its constraint
   * @throws IllegalStateException naming the first required module with no BOM constraint
   */
  static void requireCoverage(List<ModuleFacts> descriptors, Map<String, BomConstraint> gavs) {
    var workspace = descriptors.stream().map(ModuleFacts::module).collect(Collectors.toSet());
    for (var facts : descriptors) {
      for (var required : facts.requires()) {
        if (!gavs.containsKey(required) && !workspace.contains(required) && !isSystemModule(required)) {
          throw new IllegalStateException(
            "module " + required + " is required by " + facts.module() + " but has no BOM constraint"
          );
        }
      }
    }
  }

  private static boolean isSystemModule(String name) {
    return ModuleFinder.ofSystem().find(name).isPresent();
  }

  private static String gav(BomConstraint constraint) {
    return constraint.group() + GAV_SEPARATOR + constraint.artifact() + GAV_SEPARATOR + constraint.version();
  }
}
