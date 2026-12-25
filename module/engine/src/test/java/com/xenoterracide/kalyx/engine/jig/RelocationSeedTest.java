// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RelocationSeedTest {

  @TempDir
  private Path tempDir;

  @Test
  void writeSeedsTheRelocationRecordJigReads() throws Exception {
    var locations = Files.createDirectories(this.tempDir.resolve("locations"));
    var pin = new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2");

    new RelocationSeed(locations).write(pin);

    var record = locations.resolve("org/codehaus/module/org.codehaus.stax2/4.3.0");
    var pom = record.resolve("org.codehaus.stax2-4.3.0.pom");
    assertThat(pom).hasContent(
      """
      <?xml version="1.0" encoding="UTF-8"?>
      <project
        xmlns="http://maven.apache.org/POM/4.0.0"
        xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
        xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd"
      >
        <modelVersion>4.0.0</modelVersion>
        <groupId>org.codehaus.module</groupId>
        <artifactId>org.codehaus.stax2</artifactId>
        <version>4.3.0</version>
        <packaging>pom</packaging>
        <distributionManagement>
          <relocation>
            <groupId>org.codehaus.woodstox</groupId>
            <artifactId>stax2-api</artifactId>
          </relocation>
        </distributionManagement>
      </project>"""
    );
    assertThat(Files.readString(record.resolve("org.codehaus.stax2-4.3.0.pom.sha1"))).isEqualTo(sha1(pom));
    assertThat(Files.readString(record.resolve("_remote.repositories"))).contains(
      "org.codehaus.stax2-4.3.0.pom>jig-location="
    );
  }

  @Test
  void writeSkipsARecordItAlreadySeeded() throws IOException {
    var locations = Files.createDirectories(this.tempDir.resolve("locations"));
    var seed = new RelocationSeed(locations);
    var pin = new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2");
    seed.write(pin);
    var record = locations.resolve("org/codehaus/module/org.codehaus.stax2/4.3.0");
    var marker = record.resolve("_remote.repositories");
    Files.writeString(marker, "sentinel");

    seed.write(pin);

    assertThat(marker).hasContent("sentinel");
  }

  @Test
  void writeRewritesARecordThatRelocatesTheNameElsewhere() throws Exception {
    var locations = Files.createDirectories(this.tempDir.resolve("locations"));
    var record = Files.createDirectories(locations.resolve("org/codehaus/module/org.codehaus.stax2/4.3.0"));
    var pom = record.resolve("org.codehaus.stax2-4.3.0.pom");
    Files.writeString(pom, "<relocation>com.example:legacy-stax</relocation>");
    Files.writeString(record.resolve("_remote.repositories"), "sentinel");
    var pin = new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2");

    new RelocationSeed(locations).write(pin);

    assertThat(pom)
      .content()
      .contains("<groupId>org.codehaus.woodstox</groupId>")
      .contains("<artifactId>stax2-api</artifactId>");
    assertThat(Files.readString(record.resolve("org.codehaus.stax2-4.3.0.pom.sha1"))).isEqualTo(sha1(pom));
    assertThat(Files.readString(record.resolve("_remote.repositories"))).contains("jig-location=");
  }

  @Test
  void writeCreatesTheLocationsRootWhenTheCacheIsCold() {
    var pin = new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2");

    new RelocationSeed(this.tempDir.resolve("absent")).write(pin);

    var record = this.tempDir.resolve("absent/org/codehaus/module/org.codehaus.stax2/4.3.0");
    assertThat(record.resolve("org.codehaus.stax2-4.3.0.pom")).isRegularFile();
  }

  @Test
  void writeSeedsANameThatHasNoNamespace() throws IOException {
    var locations = Files.createDirectories(this.tempDir.resolve("locations"));

    new RelocationSeed(locations).write(new BomConstraint("g", "a", "1.0", "jmod"));

    assertThat(locations.resolve("module/jmod/1.0/jmod-1.0.pom"))
      .content()
      .contains("<groupId>module</groupId>")
      .contains("<artifactId>jmod</artifactId>");
  }

  private static String sha1(Path file) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file)));
  }
}
