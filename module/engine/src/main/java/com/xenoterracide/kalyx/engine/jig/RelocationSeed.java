// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Date;
import java.util.HexFormat;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Writes the relocation record a declared module name resolves through, into jig's location
 * cache.
 *
 * <p>jig locates a module name by re-deriving Maven coordinates from the name's segments, so a
 * name like {@code org.codehaus.stax2} can never re-derive
 * {@code org.codehaus.woodstox:stax2-api}. The record says where the name really lives, the same
 * way jig's own graph walks record locatable modules.</p>
 */
public final class RelocationSeed {

  private static final String RELOCATION_POM = """
  <?xml version="1.0" encoding="UTF-8"?>
  <project
    xmlns="http://maven.apache.org/POM/4.0.0"
    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
    xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd"
  >
    <modelVersion>4.0.0</modelVersion>
    <groupId>${locationGroup}</groupId>
    <artifactId>${name}</artifactId>
    <version>${version}</version>
    <packaging>pom</packaging>
    <distributionManagement>
      <relocation>
        <groupId>${group}</groupId>
        <artifactId>${artifact}</artifactId>
      </relocation>
    </distributionManagement>
  </project>""";

  private final Path locations;

  /**
   * Binds the seed to jig's location cache.
   *
   * @param locations jig's {@code repository/locations} directory
   */
  public RelocationSeed(Path locations) {
    this.locations = Objects.requireNonNull(locations, "locations");
  }

  /**
   * Binds the seed to the running user's cache: {@code XDG_CACHE_HOME}, or {@code ~/.cache}.
   *
   * @return the seed bound to jig's default location cache
   */
  public static RelocationSeed inTheDefaultCache() {
    var home = System.getenv("XDG_CACHE_HOME");
    var cache = home == null || home.isBlank() ? Path.of(System.getProperty("user.home"), ".cache") : Path.of(home);
    return new RelocationSeed(cache.resolve("com.netflix.tools.jig").resolve("repository").resolve("locations"));
  }

  /**
   * Writes the relocation record of a pin whose module name the BOM declares, unless the cache
   * already holds one.
   *
   * @param pin the declared pin
   * @throws IllegalStateException when jig's location cache does not exist, naming the module and
   *         the cache; a lookup jig performs creates the cache
   * @throws UncheckedIOException when the record cannot be written
   */
  public void write(BomConstraint pin) {
    Objects.requireNonNull(pin, "pin");
    var name = Objects.requireNonNull(pin.moduleName(), "moduleName");
    var record = this.record(name, pin.version());
    var pom = record.resolve(name + "-" + pin.version() + ".pom");
    if (Files.isRegularFile(pom)) {
      return;
    }
    if (!Files.isDirectory(this.locations)) {
      throw missingCache(name);
    }
    try {
      Files.createDirectories(record);
      var content = relocationPom(name, pin);
      // the pom lands last: a partial write must not leave a record the skip-check above trusts
      Files.writeString(record.resolve("_remote.repositories"), repositoryMarker(pom));
      Files.writeString(pom.resolveSibling(pom.getFileName() + ".sha1"), sha1(content));
      Files.writeString(pom, content);
    } catch (IOException e) {
      throw new UncheckedIOException("could not write the relocation record of " + name, e);
    }
  }

  private IllegalStateException missingCache(String name) {
    var message =
      "jig's location cache " +
      this.locations +
      " does not exist; module " +
      name +
      " needs a record, and jig creates the cache on its first lookup; an entry without " +
      "<classifier> primes it";
    return new IllegalStateException(message);
  }

  private static String relocationPom(String name, BomConstraint pin) {
    return RELOCATION_POM.replace("${locationGroup}", locationGroup(name))
      .replace("${name}", name)
      .replace("${version}", pin.version())
      .replace("${group}", pin.group())
      .replace("${artifact}", pin.artifact());
  }

  private static String repositoryMarker(Path pom) {
    var marker =
      "#NOTE: This is a Maven Resolver internal implementation file, " +
      "its format can be changed without prior notice.\n" +
      "#" +
      new Date() +
      "\n" +
      pom.getFileName() +
      ">jig-location=\n";
    return marker;
  }

  private Path record(String name, String version) {
    var namespace = namespace(name);
    var group = namespace == null ? this.locations : this.locations.resolve(namespace.replace('.', '/'));
    return group.resolve("module").resolve(name).resolve(version);
  }

  private static String locationGroup(String name) {
    var namespace = namespace(name);
    return namespace == null ? "module" : namespace + ".module";
  }

  @Nullable
  private static String namespace(String name) {
    var dot = name.lastIndexOf('.');
    return dot < 0 ? null : name.substring(0, dot);
  }

  private static String sha1(String content) {
    try {
      var digest = MessageDigest.getInstance("SHA-1").digest(content.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("the JVM provides no SHA-1", e);
    }
  }
}
