// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Generates a project's {@code kalyx.lock} from its BOM.
 */
public final class LockGenerator {

  private static final String SCOPE = "product";

  private static final Pattern ORIGIN = Pattern.compile("<origin>([^<]+)</origin>");

  private static final Pattern ORIGIN_PURL = Pattern.compile("pkg:maven/([^/]+)/(.+)@([^@?]+)");

  /**
   * Generates the lock of a project from its BOM constraints, writing nothing.
   *
   * <p>Every BOM entry is resolved to its module and jar, and the workspace descriptors are
   * compiled against those jars to learn what each module requires; a required module with no
   * BOM entry fails the generation naming the module. The pins cover the compile-time closure of
   * the BOM entries: each closure jar's true coordinates are read from its cache POM's
   * {@code <origin>} purl, and every pin is sha256-digested, product-scoped, advisory-OK, and
   * unsigned. The caller owns the lock file.</p>
   *
   * @param projectRoot the project root holding {@code src/<module>/main/java/module-info.java}
   * @param bomPom the BOM pom.xml whose {@code dependencyManagement} pins the closure
   * @return the generated lock
   * @throws IllegalStateException when a BOM entry cannot be resolved or mapped, a descriptor
   *         requires a module with no BOM constraint, or the closure cannot be extracted
   * @throws UncheckedIOException when the engine's working files cannot be read or written
   */
  public KalyxLock generate(Path projectRoot, Path bomPom) {
    Objects.requireNonNull(projectRoot, "projectRoot");
    Objects.requireNonNull(bomPom, "bomPom");
    var constraints = BomReader.read(bomPom);
    var jig = JigTool.locate();
    var pins = pinModules(jig, constraints);
    var argfile = pins.isEmpty() ? Argfile.empty() : JigResolver.resolve(jig, pins);
    var bom = bomModules(jig, pins, argfile);
    var descriptors = DescriptorReader.read(projectRoot, bom.jars());
    checkBomCoverage(descriptors, bom.gavs());
    return new KalyxLock(closure(jig, argfile.modulePath()));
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

  private static BomModules bomModules(JigTool jig, Map<String, BomConstraint> pins, Argfile argfile) {
    var gavs = new LinkedHashMap<String, BomConstraint>();
    var jars = new ArrayList<Path>();
    pins.forEach((module, pin) -> {
      var jar = pinJar(argfile.modulePath(), module, pin);
      var name = moduleName(jig, jar, pin);
      if (gavs.putIfAbsent(name, pin) != null) {
        throw new IllegalStateException("two BOM entries provide module " + name);
      }
      jars.add(jar);
    });
    return new BomModules(gavs, List.copyOf(jars));
  }

  private static Path pinJar(List<Path> modulePath, String module, BomConstraint pin) {
    var expected = module + "-" + pin.version() + ".jar";
    return modulePath
      .stream()
      .filter(path -> named(path, expected))
      .findFirst()
      .orElseThrow(() ->
        new IllegalStateException("jig's cache provided no jar for module " + module + " @" + pin.version())
      );
  }

  private static boolean named(Path path, String fileName) {
    var name = path.getFileName();
    return name != null && name.toString().equals(fileName);
  }

  /**
   * Fails naming every module a descriptor requires that neither the BOM nor the JDK provides.
   *
   * <p>The BOM constrains external artifacts; JDK system modules carry no GAV and are satisfied
   * by the toolchain, so a required system module is exempt.</p>
   *
   * @param descriptors the workspace's descriptor facts
   * @param gavs the modules the BOM pins, module name to its constraint
   * @throws IllegalStateException naming the first required module with no BOM constraint
   */
  static void checkBomCoverage(List<ModuleFacts> descriptors, Map<String, BomConstraint> gavs) {
    for (var facts : descriptors) {
      for (var required : facts.requires()) {
        if (!gavs.containsKey(required) && !isSystemModule(required)) {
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
      var gav = cachedGav(jar);
      artifacts.add(
        new LockedArtifact(
          SCOPE,
          moduleName(jig, jar, gav),
          gav.group(),
          gav.artifact(),
          gav.version(),
          sha256(jar),
          "",
          AdvisoryState.OK
        )
      );
    }
    return List.copyOf(artifacts);
  }

  private static String moduleName(JigTool jig, Path jar, BomConstraint gav) {
    var fromJar = DescriptorReader.jarModuleName(jar);
    if (fromJar.isPresent()) {
      return fromJar.get();
    }
    return jig
      .lookupModule(gav.group(), gav.artifact(), gav.version())
      .orElseThrow(() -> new IllegalStateException("no module name for " + gav(gav) + " (jar " + jar + ")"));
  }

  /**
   * Reads the true coordinates of a resolved jar from its sibling cache POM's {@code <origin>}
   * purl — the only proven module-to-GAV source in jig's cache.
   *
   * @param jar the resolved jar, whose sibling {@code .pom} carries the origin
   * @return the jar's Maven coordinates
   * @throws IllegalStateException when the POM or its origin is missing or unparsable; the
   *         message names the jar
   * @throws UncheckedIOException when the sibling POM cannot be read; the message names the jar
   */
  static BomConstraint cachedGav(Path jar) {
    var pom = jar.resolveSibling(pomName(jar));
    var origin = readOrigin(pom, jar);
    var purl = ORIGIN_PURL.matcher(origin);
    if (!purl.matches()) {
      throw new IllegalStateException("unparsable <origin> purl " + origin + " in " + namesJar(pom, jar));
    }
    return new BomConstraint(purl.group(1), purl.group(2), purl.group(3));
  }

  private static String pomName(Path jar) {
    var fileName = jar.getFileName();
    if (fileName == null) {
      throw new IllegalStateException("no file name on " + jar + ": not a cached artifact");
    }
    return fileName.toString().replaceFirst("\\.jar$", ".pom");
  }

  private static String readOrigin(Path pom, Path jar) {
    try {
      var origin = ORIGIN.matcher(Files.readString(pom));
      if (!origin.find()) {
        throw new IllegalStateException("no <origin> purl in " + namesJar(pom, jar) + " — jig's cache format changed");
      }
      return origin.group(1);
    } catch (IOException e) {
      throw new UncheckedIOException("could not read " + namesJar(pom, jar), e);
    }
  }

  private static String namesJar(Path pom, Path jar) {
    return pom + " of jar " + jar;
  }

  /**
   * Digests a file to lowercase hex.
   *
   * @param file the file to digest
   * @return the file's SHA-256, 64 lowercase hex characters
   * @throws UncheckedIOException when the file cannot be read
   */
  static String sha256(Path file) {
    var digest = newDigest();
    try (var input = Files.newInputStream(file)) {
      digest.update(input.readAllBytes());
    } catch (IOException e) {
      throw new UncheckedIOException("could not digest " + file, e);
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  private static MessageDigest newDigest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("no SHA-256 on this JVM", e);
    }
  }

  private static String gav(BomConstraint constraint) {
    return constraint.group() + ":" + constraint.artifact() + ":" + constraint.version();
  }

  record BomModules(Map<String, BomConstraint> gavs, List<Path> jars) {}
}
