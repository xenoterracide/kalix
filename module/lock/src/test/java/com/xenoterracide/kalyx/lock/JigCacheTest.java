// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JigCacheTest {

  @TempDir
  private Path tempDir;

  @Test
  void artifactFileUsesTheTwoSegmentNamespaceLayout() {
    var pin = new LockedArtifact(
      "product",
      "org.apache.commons.lang3",
      "org.apache.commons",
      "commons-lang3",
      "3.18.0",
      "pinned",
      "",
      AdvisoryState.OK
    );

    assertThat(new JigCache(this.tempDir).artifactFile(pin)).isEqualTo(
      this.tempDir.resolve("org/apache/org.apache.commons.lang3/3.18.0/org.apache.commons.lang3-3.18.0.jar")
    );
  }

  @Test
  void cachedGavReadsTheOriginPurlOfTheSiblingPom() throws Exception {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");
    Files.writeString(
      this.tempDir.resolve("org.junit.jupiter-6.1.3.pom"),
      """
      <project>
        <properties>
          <origin>pkg:maven/org.junit.jupiter/junit-jupiter@6.1.3</origin>
        </properties>
      </project>
      """
    );

    assertThat(JigCache.cachedGav(jar)).isEqualTo(new BomConstraint("org.junit.jupiter", "junit-jupiter", "6.1.3"));
  }

  @Test
  void cachedGavFailsNamingTheJarWhenTheOriginIsMissing() throws Exception {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");
    Files.writeString(this.tempDir.resolve("org.junit.jupiter-6.1.3.pom"), "<project><properties /></project>");

    assertThatThrownBy(() -> JigCache.cachedGav(jar))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsNamingTheJarWhenTheSiblingPomIsMissing() {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");

    assertThatThrownBy(() -> JigCache.cachedGav(jar))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsWhenTheOriginPurlCarriesAQualifierSuffix() throws Exception {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");
    Files.writeString(
      this.tempDir.resolve("org.junit.jupiter-6.1.3.pom"),
      """
      <project>
        <properties>
          <origin>pkg:maven/org.junit.jupiter/junit-jupiter@6.1.3?repository=x</origin>
        </properties>
      </project>
      """
    );

    assertThatThrownBy(() -> JigCache.cachedGav(jar))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("unparsable <origin> purl")
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsWhenTheOriginPurlIsUnparsable() throws Exception {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");
    Files.writeString(
      this.tempDir.resolve("org.junit.jupiter-6.1.3.pom"),
      """
      <project>
        <properties>
          <origin>garbage</origin>
        </properties>
      </project>
      """
    );

    assertThatThrownBy(() -> JigCache.cachedGav(jar))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsNamingTheJarWhenItHasNoFileName() {
    assertThatThrownBy(() -> JigCache.cachedGav(Path.of("/")))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("no file name on /: not a cached artifact");
  }

  @Test
  void jarModuleNameFailsWhenTheJarCannotBeOpened() {
    assertThatThrownBy(() -> JigCache.jarModuleName(this.tempDir.resolve("no-such.jar")))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining("no-such.jar");
  }
}
