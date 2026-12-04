// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BomReaderTest {

  @TempDir
  private Path tempDir;

  @Test
  void readReturnsExactlyTheManagedConstraints() throws Exception {
    var pom = Path.of(BomReaderTest.class.getResource("/bom/pom.xml").toURI());

    assertThat(BomReader.read(pom)).containsExactly(
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0"),
      new BomConstraint("org.junit.jupiter", "junit-jupiter", "6.1.3"),
      new BomConstraint("org.junit.platform", "junit-platform-console", "6.1.3")
    );
  }

  @Test
  void readReturnsEmptyWhenPomHasNoDependencyManagement() throws Exception {
    var pom = this.tempDir.resolve("pom.xml");
    Files.writeString(
      pom,
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <dependencies>
          <dependency>
            <groupId>org.apache.commons</groupId>
            <artifactId>commons-lang3</artifactId>
            <version>3.17.0</version>
          </dependency>
        </dependencies>
      </project>
      """
    );

    assertThat(BomReader.read(pom)).isEmpty();
  }

  @Test
  void readFailsNamingTheFileOnMalformedPom() throws Exception {
    var pom = this.tempDir.resolve("pom.xml");
    Files.writeString(pom, "{ not xml");

    assertThatThrownBy(() -> BomReader.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(pom.toString());
  }

  @Test
  void readFailsNamingTheFileWhenAManagedEntryHasNoVersion() throws Exception {
    var pom = this.tempDir.resolve("pom.xml");
    Files.writeString(
      pom,
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <dependencyManagement>
          <dependencies>
            <dependency>
              <groupId>org.apache.commons</groupId>
              <artifactId>commons-lang3</artifactId>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """
    );

    assertThatThrownBy(() -> BomReader.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(pom.toString())
      .hasMessageContaining("commons-lang3");
  }

  @Test
  void readFailsNamingTheFileWhenMissing() {
    var pom = this.tempDir.resolve("pom.xml");

    assertThatThrownBy(() -> BomReader.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(pom.toString());
  }
}
