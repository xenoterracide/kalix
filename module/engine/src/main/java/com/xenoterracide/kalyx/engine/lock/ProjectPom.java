// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.lock;

import com.xenoterracide.kalyx.engine.jig.BomConstraint;
import com.xenoterracide.kalyx.engine.jig.JigTool;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;
import org.jspecify.annotations.Nullable;

/** A pom.xml's {@code dependencyManagement} constraints and declared subprojects. */
public final class ProjectPom {

  private static final String GAV_SEPARATOR = ":";

  private static final Pattern LITERAL_VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.+\\-]*");

  private static final Pattern MODULE_NAME = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");

  private final List<BomConstraint> constraints;

  private final List<String> subprojects;

  private ProjectPom(List<BomConstraint> constraints, List<String> subprojects) {
    this.constraints = List.copyOf(constraints);
    this.subprojects = List.copyOf(subprojects);
  }

  /**
   * Reads every managed entry of the pom.xml as a constraint, and its declared subprojects.
   *
   * @param pomXml the BOM pom.xml to read
   * @return the project pom: empty constraints when the file has no {@code dependencyManagement}
   *         section, empty subprojects when it declares no {@code <modules>}
   * @throws IllegalArgumentException if the file is missing or malformed, or a managed entry
   *         has no {@code <version>} or has a non-literal version
   */
  public static ProjectPom read(Path pomXml) {
    Objects.requireNonNull(pomXml, "pomXml");
    try (Reader reader = Files.newBufferedReader(pomXml, StandardCharsets.UTF_8)) {
      var model = new MavenXpp3Reader().read(reader);
      var management = model.getDependencyManagement();
      if (management == null) {
        return new ProjectPom(List.of(), model.getModules());
      }
      return new ProjectPom(
        management
          .getDependencies()
          .stream()
          .map(dep -> constraint(dep, pomXml))
          .toList(),
        model.getModules()
      );
    } catch (IOException | XmlPullParserException e) {
      throw new IllegalArgumentException("could not read BOM: " + pomXml, e);
    }
  }

  private static BomConstraint constraint(Dependency dep, Path pomXml) {
    var entry = "managed entry " + dep.getGroupId() + GAV_SEPARATOR + dep.getArtifactId() + " in " + pomXml;
    var version = dep.getVersion();
    if (version == null || version.isBlank()) {
      throw new IllegalArgumentException(entry + " has no <version>");
    }
    if (
      !LITERAL_VERSION.matcher(version).matches() ||
      version.endsWith("+") ||
      version.endsWith(".x") ||
      version.endsWith(".X")
    ) {
      throw new IllegalArgumentException(entry + " has a non-exact <version>: " + version);
    }
    return new BomConstraint(dep.getGroupId(), dep.getArtifactId(), version, moduleName(dep, entry));
  }

  @Nullable
  private static String moduleName(Dependency dep, String entry) {
    var classifier = dep.getClassifier();
    var moduleName = classifier == null || classifier.isBlank() ? null : classifier;
    if (moduleName != null && !MODULE_NAME.matcher(moduleName).matches()) {
      throw new IllegalArgumentException(entry + " declares an invalid module name: " + moduleName);
    }
    return moduleName;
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
   * Returns the pom's declared subprojects.
   *
   * @return the {@code <modules>} entries, root-relative directories, empty when the pom declares
   *         none
   */
  public List<String> subprojects() {
    return this.subprojects;
  }

  /**
   * Maps every constraint to the module it resolves through: a constraint that declares a module
   * name keeps it, and jig names the rest.
   *
   * @param jig the engine's jig tool
   * @return the constraints keyed by module, in constraint order
   * @throws IllegalStateException when jig cannot map an entry or two entries map to one module
   */
  public Map<String, BomConstraint> pins(JigTool jig) {
    var pins = new LinkedHashMap<String, BomConstraint>();
    for (var constraint : this.constraints) {
      var module =
        constraint.moduleName() == null
          ? jig
              .lookupModule(constraint.group(), constraint.artifact(), constraint.version())
              .orElseThrow(() -> new IllegalStateException("jig could not map " + gav(constraint) + " to a module"))
          : constraint.moduleName();
      if (pins.putIfAbsent(module, constraint) != null) {
        throw new IllegalStateException("the BOM maps two entries to module " + module);
      }
    }
    return pins;
  }

  private static String gav(BomConstraint constraint) {
    return constraint.group() + GAV_SEPARATOR + constraint.artifact() + GAV_SEPARATOR + constraint.version();
  }
}
