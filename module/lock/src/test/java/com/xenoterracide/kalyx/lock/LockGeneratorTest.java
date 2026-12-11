// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LockGeneratorTest {

  @TempDir
  private Path tempDir;

  @Test
  void coverageCheckFailsNamingTheModuleWithNoBomConstraint() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("org.apache.commons.lang3")));

    assertThatThrownBy(() -> LockGenerator.checkBomCoverage(facts, Map.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("org.apache.commons.lang3")
      .hasMessageContaining("no BOM constraint");
  }

  @Test
  void coverageCheckAcceptsRequiresCoveredByTheBom() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("org.apache.commons.lang3")));
    var pins = Map.<String, BomConstraint>of(
      "org.apache.commons.lang3",
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0")
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, pins)).doesNotThrowAnyException();
  }

  @Test
  void coverageCheckExemptsJdkSystemModules() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("java.logging", "org.apache.commons.lang3")));
    var pins = Map.<String, BomConstraint>of(
      "org.apache.commons.lang3",
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0")
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, pins)).doesNotThrowAnyException();
  }

  @Test
  void coverageCheckExemptsWorkspaceSiblings() {
    var facts = List.of(
      new ModuleFacts("com.example.provider", List.of()),
      new ModuleFacts("com.example.dep", List.of("com.example.provider"))
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, Map.of())).doesNotThrowAnyException();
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

    assertThat(LockGenerator.cachedGav(jar)).isEqualTo(
      new BomConstraint("org.junit.jupiter", "junit-jupiter", "6.1.3")
    );
  }

  @Test
  void cachedGavFailsNamingTheJarWhenTheOriginIsMissing() throws Exception {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");
    Files.writeString(this.tempDir.resolve("org.junit.jupiter-6.1.3.pom"), "<project><properties /></project>");

    assertThatThrownBy(() -> LockGenerator.cachedGav(jar))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsNamingTheJarWhenTheSiblingPomIsMissing() {
    var jar = this.tempDir.resolve("org.junit.jupiter-6.1.3.jar");

    assertThatThrownBy(() -> LockGenerator.cachedGav(jar))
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

    assertThatThrownBy(() -> LockGenerator.cachedGav(jar))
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

    assertThatThrownBy(() -> LockGenerator.cachedGav(jar))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(jar.toString());
  }

  @Test
  void cachedGavFailsNamingTheJarWhenItHasNoFileName() {
    assertThatThrownBy(() -> LockGenerator.cachedGav(Path.of("/")))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("no file name on /: not a cached artifact");
  }

  @Test
  void parseReadsTheModulePathAndRootModules() throws Exception {
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(
      argfile,
      """
      --module-path
      /cache/one.jar:/cache/two.jar
      --add-modules
      org.junit.jupiter,org.junit.platform.console
      """
    );

    var parsed = Argfile.parse(argfile);

    assertThat(parsed.modulePath()).containsExactly(Path.of("/cache/one.jar"), Path.of("/cache/two.jar"));
    assertThat(parsed.addModules()).containsExactly("org.junit.jupiter", "org.junit.platform.console");
  }

  @Test
  void parseFailsWhenTheOptionIsMissing() throws Exception {
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(argfile, "--add-modules\norg.junit.jupiter\n");

    assertThatThrownBy(() -> Argfile.parse(argfile))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(argfile.toString())
      .hasMessageContaining("--module-path");
  }

  @Test
  void parseFailsWhenTheFileIsUnreadable() {
    assertThatThrownBy(() -> Argfile.parse(this.tempDir.resolve("no-such.args")))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining("no-such.args");
  }
}
