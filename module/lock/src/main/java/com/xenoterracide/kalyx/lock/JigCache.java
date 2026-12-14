// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/**
 * Jig's module cache: locates pinned jars and reads their cached metadata.
 */
public final class JigCache {

  private static final Pattern SEGMENT_SEPARATOR = Pattern.compile("\\.");

  private static final String CACHE_APPLICATION = "com.netflix.tools.jig";

  private static final String CACHE_REPOSITORY = "repository/modules";

  private static final String CACHE_FALLBACK = ".cache";

  /** the cache's namespace depth: {@code org.apache.commons.lang3} files live under {@code org/apache}. */
  private static final int NAMESPACE_DEPTH = 2;

  private static final Pattern ORIGIN = Pattern.compile("<origin>([^<]+)</origin>");

  private static final Pattern ORIGIN_PURL = Pattern.compile("pkg:maven/([^/]+)/(.+)@([^@?]+)");

  private final Path modulesRoot;

  /**
   * Binds the cache to its modules root.
   *
   * @param modulesRoot the module cache root
   */
  public JigCache(Path modulesRoot) {
    this.modulesRoot = Objects.requireNonNull(modulesRoot, "modulesRoot");
  }

  /**
   * Opens the current user's default jig cache.
   *
   * @return the cache under {@code XDG_CACHE_HOME}, or under {@code user.home/.cache} when unset
   * @throws IllegalStateException when neither the environment nor {@code user.home} locates a cache
   */
  public static JigCache atUserDefault() {
    var xdg = System.getenv("XDG_CACHE_HOME");
    var cache = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(userHome()).resolve(CACHE_FALLBACK);
    return new JigCache(cache.resolve(CACHE_APPLICATION).resolve(CACHE_REPOSITORY));
  }

  /**
   * Locates a pin's file in jig's module cache.
   *
   * <p>A pin's file lives at
   * {@code <modulesRoot>/<module's first two name segments>/<module>/<version>/<module>-<version>.jar}
   * — the layout jig writes, recorded by the spike.</p>
   *
   * @param pin the artifact pin
   * @return the pinned jar's path
   */
  public Path artifactFile(LockedArtifact pin) {
    var namespace = Arrays.stream(SEGMENT_SEPARATOR.split(pin.module()))
      .limit(NAMESPACE_DEPTH)
      .map(Path::of)
      .reduce(this.modulesRoot, Path::resolve);
    return namespace
      .resolve(pin.module())
      .resolve(pin.version())
      .resolve(pin.module() + "-" + pin.version() + ".jar");
  }

  private static String userHome() {
    return ObjectTools.illegalStateNull(System.getProperty("user.home"), "no user.home property");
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
    var fileName = ObjectTools.illegalStateNull(
      jar.getFileName(),
      "no file name on " + jar + ": not a cached artifact"
    );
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
   * Reads a jar's real module name from its {@code module-info.class}.
   *
   * @param jar the jar to read
   * @return the module name, or empty when the jar has no compiled module descriptor — an
   *         automatic-module jar, including a multi-release jar whose descriptor lives in a
   *         versioned directory
   * @throws UncheckedIOException when the jar cannot be opened or read
   */
  static Optional<String> jarModuleName(Path jar) {
    try (var jarFile = new JarFile(jar.toFile())) {
      return moduleDescriptorOf(jarFile).map(ModuleDescriptor::name);
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the module name of " + jar, e);
    }
  }

  private static Optional<ModuleDescriptor> moduleDescriptorOf(JarFile jarFile) throws IOException {
    var entry = jarFile.getJarEntry("module-info.class");
    if (entry == null) {
      return Optional.empty();
    }
    try (var input = jarFile.getInputStream(entry)) {
      return Optional.of(ModuleDescriptor.read(input));
    }
  }
}
