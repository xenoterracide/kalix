// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    var bom = Bom.read(bomPom);
    var pins = bom.pins(this.jig);
    try (var resolution = new Resolver(this.jig).resolve(pins)) {
      var modules = bomModules(this.jig, pins, resolution);
      var facts = new Workspace(projectRoot)
        .read(modules.jars(), "read")
        .stream()
        .map(WorkspaceModule::facts)
        .sorted(Comparator.comparing(ModuleFacts::module))
        .toList();
      Bom.requireCoverage(facts, modules.gavs());
      return new KalyxLock(closure(this.jig, resolution.modulePath()));
    }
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
