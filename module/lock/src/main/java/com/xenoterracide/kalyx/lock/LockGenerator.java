// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.lang.module.ModuleFinder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Generates a project's {@code kalyx.lock} from its BOM.
 */
public final class LockGenerator {

  private static final String SCOPE = "product";

  private static final Logger LOG = LogManager.getLogger();

  private final JigTool jig;

  /**
   * Binds the generator to jig.
   *
   * @param jig the engine's jig tool
   */
  public LockGenerator(JigTool jig) {
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Generates the lock of a project from its BOM constraints, writing nothing.
   *
   * <p>Every BOM entry is resolved to its module and jar, and the workspace descriptors are
   * compiled against those jars to learn what each module requires; a required module that
   * neither the BOM, the JDK, nor the workspace provides fails the generation naming the module.
   * The pins cover the compile-time closure of the BOM entries: each closure jar's true
   * coordinates are read from its cache POM's {@code <origin>} purl, and every pin is
   * sha256-digested, product-scoped, advisory-OK, and unsigned. The caller owns the lock
   * file.</p>
   *
   * @param projectRoot the project root holding {@code src/<module>/main/java/module-info.java}
   * @param bomPom the BOM pom.xml whose {@code dependencyManagement} pins the closure
   * @return the generated lock
   * @throws IllegalStateException when a BOM entry cannot be resolved or mapped, a descriptor
   *         requires a module the BOM, JDK, and workspace all fail to provide, or the closure
   *         cannot be extracted
   * @throws java.io.UncheckedIOException when the engine's working files cannot be read or written
   */
  public KalyxLock generate(Path projectRoot, Path bomPom) {
    Objects.requireNonNull(projectRoot, "projectRoot");
    Objects.requireNonNull(bomPom, "bomPom");
    LOG.info("generating the lock of {}", projectRoot);
    var constraints = BomTools.read(bomPom);
    var pins = pinModules(this.jig, constraints);
    try (var resolution = new Resolver(this.jig).resolve(pins)) {
      var bom = bomModules(this.jig, pins, resolution);
      var descriptors = DescriptorTools.read(projectRoot, bom.jars());
      checkBomCoverage(descriptors, bom.gavs());
      return new KalyxLock(closure(this.jig, resolution.modulePath()));
    }
  }

  private static Map<String, BomConstraint> pinModules(JigTool jig, List<BomConstraint> constraints) {
    var pins = new LinkedHashMap<String, BomConstraint>();
    for (var constraint : constraints) {
      var module = jig
        .lookupModule(constraint.group(), constraint.artifact(), constraint.version())
        .orElseThrow(() -> new IllegalStateException("jig could not map " + gav(constraint) + " to a module"));
      if (pins.putIfAbsent(module, constraint) != null) {
        throw new IllegalStateException("the BOM maps two entries to module " + module);
      }
    }
    return pins;
  }

  private static BomModules bomModules(JigTool jig, Map<String, BomConstraint> pins, Resolution resolution) {
    var gavs = new LinkedHashMap<String, BomConstraint>();
    var jars = new ArrayList<Path>();
    pins.forEach((module, pin) -> {
      var jar = resolution.jarFor(module, pin.version());
      var name = moduleName(jig, jar, pin);
      if (gavs.putIfAbsent(name, pin) != null) {
        throw new IllegalStateException("two BOM entries provide module " + name);
      }
      jars.add(jar);
    });
    return new BomModules(gavs, List.copyOf(jars));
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
  static void checkBomCoverage(List<ModuleFacts> descriptors, Map<String, BomConstraint> gavs) {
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

  private static List<LockedArtifact> closure(JigTool jig, List<Path> modulePath) {
    var artifacts = new ArrayList<LockedArtifact>(modulePath.size());
    for (var jar : modulePath) {
      var gav = JigCache.cachedGav(jar);
      artifacts.add(
        new LockedArtifact(
          SCOPE,
          moduleName(jig, jar, gav),
          gav.group(),
          gav.artifact(),
          gav.version(),
          DigestTools.sha256(jar),
          "",
          AdvisoryState.OK
        )
      );
    }
    return List.copyOf(artifacts);
  }

  private static String moduleName(JigTool jig, Path jar, BomConstraint gav) {
    var fromJar = JigCache.jarModuleName(jar);
    if (fromJar.isPresent()) {
      return fromJar.get();
    }
    return jig
      .lookupModule(gav.group(), gav.artifact(), gav.version())
      .orElseThrow(() -> new IllegalStateException("no module name for " + gav(gav) + " (jar " + jar + ")"));
  }

  private static String gav(BomConstraint constraint) {
    return constraint.group() + ":" + constraint.artifact() + ":" + constraint.version();
  }

  record BomModules(Map<String, BomConstraint> gavs, List<Path> jars) {}
}
