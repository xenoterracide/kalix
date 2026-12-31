// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.engine.jig.BomConstraint;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectPomTest {

  @TempDir
  private Path tempDir;

  @Test
  void readReturnsExactlyTheManagedConstraints() throws Exception {
    var pom = Path.of(ProjectPomTest.class.getResource("/bom/pom.xml").toURI());

    assertThat(ProjectPom.read(pom).constraints()).containsExactly(
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0"),
      new BomConstraint("org.junit.jupiter", "junit-jupiter", "6.1.3"),
      new BomConstraint("org.junit.platform", "junit-platform-console", "6.1.3")
    );
  }

  @Test
  void readReturnsTheModuleNamesThePomDeclares() throws Exception {
    var pom = this.tempDir.resolve("pom.xml");
    Files.writeString(
      pom,
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <dependencyManagement>
          <dependencies>
            <dependency>
              <groupId>org.apache.commons</groupId>
              <artifactId>commons-lang3</artifactId>
              <version>3.18.0</version>
            </dependency>
            <dependency>
              <groupId>org.junit.jupiter</groupId>
              <artifactId>junit-jupiter</artifactId>
              <version>6.1.3</version>
              <classifier></classifier>
            </dependency>
            <dependency>
              <groupId>org.codehaus.woodstox</groupId>
              <artifactId>stax2-api</artifactId>
              <version>4.3.0</version>
              <classifier>org.codehaus.stax2</classifier>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """
    );

    assertThat(ProjectPom.read(pom).constraints()).containsExactly(
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0", null),
      new BomConstraint("org.junit.jupiter", "junit-jupiter", "6.1.3", null),
      new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2")
    );
  }

  @Test
  void readRejectsAModuleNameThatIsNotAnIdentifier() throws Exception {
    var pom = writeManagedName("../not/a-module");
    var expected =
      "managed entry org.apache.commons:commons-lang3 in " + pom + " declares an invalid module name: ../not/a-module";

    assertThatThrownBy(() -> ProjectPom.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage(expected);
  }

  @Test
  void readReturnsTheDeclaredSubprojects() throws Exception {
    var pom = Path.of(ProjectPomTest.class.getResource("/bom/pom.xml").toURI());

    assertThat(ProjectPom.read(pom).subprojects()).containsExactly("api", "service", "util");
  }

  @Test
  void readReturnsNoSubprojectsWhenThePomDeclaresNone() throws Exception {
    var pom = writeManagedVersion("3.17.0");

    assertThat(ProjectPom.read(pom).subprojects()).isEmpty();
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

    assertThat(ProjectPom.read(pom).constraints()).isEmpty();
  }

  @Test
  void readFailsNamingTheFileOnMalformedPom() throws Exception {
    var pom = this.tempDir.resolve("pom.xml");
    Files.writeString(pom, "{ not xml");

    assertThatThrownBy(() -> ProjectPom.read(pom).constraints())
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

    assertThatThrownBy(() -> ProjectPom.read(pom).constraints())
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(pom.toString())
      .hasMessageContaining("commons-lang3");
  }

  @Test
  void readRejectsABoundedVersionRangeBeforeResolution() throws Exception {
    var pom = writeManagedVersion("[1.0,2.0)");

    assertThatThrownBy(() -> ProjectPom.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("managed entry org.apache.commons:commons-lang3 in " + pom + " has a non-exact <version>: [1.0,2.0)");
  }

  @Test
  void readRejectsAnOpenVersionRangeBeforeResolution() throws Exception {
    var pom = writeManagedVersion("[1.0,)");

    assertThatThrownBy(() -> ProjectPom.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("managed entry org.apache.commons:commons-lang3 in " + pom + " has a non-exact <version>: [1.0,)");
  }

  @Test
  void readRejectsALowercasePatchWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2.0.x");
  }

  @Test
  void readRejectsALowercaseMinorWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2.x");
  }

  @Test
  void readRejectsADotDelimitedPlusWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2.+");
  }

  @Test
  void readRejectsATrailingPlusWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2+");
  }

  @Test
  void readRejectsAnUppercasePatchWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2.0.X");
  }

  @Test
  void readRejectsAnUppercaseMinorWildcard() throws Exception {
    assertReadRejectsNonExactVersion("2.X");
  }

  @Test
  void readReturnsAHyphenatedXQualifierAsALiteralConstraint() throws Exception {
    var pom = writeManagedVersion("1.0.0-x");

    assertThat(ProjectPom.read(pom).constraints()).containsExactly(
      new BomConstraint("org.apache.commons", "commons-lang3", "1.0.0-x")
    );
  }

  @Test
  void readRejectsABlankVersion() throws Exception {
    var pom = writeManagedVersion("   ");

    assertThatThrownBy(() -> ProjectPom.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("managed entry org.apache.commons:commons-lang3 in " + pom + " has no <version>");
  }

  @Test
  void readFailsNamingTheFileWhenMissing() {
    var pom = this.tempDir.resolve("pom.xml");

    assertThatThrownBy(() -> ProjectPom.read(pom).constraints())
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(pom.toString());
  }

  private void assertReadRejectsNonExactVersion(String version) throws Exception {
    var pom = writeManagedVersion(version);

    assertThatThrownBy(() -> ProjectPom.read(pom))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage(
        "managed entry org.apache.commons:commons-lang3 in " + pom + " has a non-exact <version>: " + version
      );
  }

  private Path writeManagedVersion(String version) throws Exception {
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
              <version>%s</version>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """.formatted(version)
    );
    return pom;
  }

  private Path writeManagedName(String classifier) throws Exception {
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
              <version>3.18.0</version>
              <classifier>%s</classifier>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """.formatted(classifier)
    );
    return pom;
  }
}
