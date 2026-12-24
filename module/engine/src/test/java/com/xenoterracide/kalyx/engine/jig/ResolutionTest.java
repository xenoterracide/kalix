// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResolutionTest {

  @TempDir
  private Path tempDir;

  @Test
  void parseReadsJigOptionsIntoAResolution() throws Exception {
    var first = this.tempDir.resolve("first.jar");
    var second = this.tempDir.resolve("second.jar");
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(
      argfile,
      "--module-path\n" + first + File.pathSeparator + second + "\n--add-modules\nfirst.module,second.module\n"
    );

    try (var resolution = Resolution.parse(argfile)) {
      assertThat(resolution.modulePath()).containsExactly(first, second);
      assertThat(resolution.addModules()).containsExactly("first.module", "second.module");
      assertThat(resolution.argfile()).isEqualTo(argfile);
      assertThat(resolution.externalArgs()).containsExactly("@" + argfile);
      assertThat(resolution.isEmpty()).isFalse();
    }
  }

  @Test
  void parseDecodesQuotedModulePathValues() throws Exception {
    var cache = this.tempDir.resolve("kalyx pr229 cache");
    var first = cache.resolve("commons-lang3-3.18.0.jar");
    var second = cache.resolve("junit-jupiter-api-6.1.3.jar");
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(
      argfile,
      "--module-path\n\"" + first + File.pathSeparator + second + "\"\n--add-modules\norg.apache.commons.lang3\n"
    );

    try (var resolution = Resolution.parse(argfile)) {
      assertThat(resolution.modulePath()).containsExactly(first, second);
    }
  }

  @Test
  void parseDecodesEscapesInsideQuotedValues() throws Exception {
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(
      argfile,
      "--module-path\n\"/tmp/cache \\\\ a\\\"quote\\\".jar" +
        ":/tmp/cache/plain.jar\"\n--add-modules\norg.apache.commons.lang3\n"
    );

    try (var resolution = Resolution.parse(argfile)) {
      assertThat(resolution.modulePath()).containsExactly(
        Path.of("/tmp/cache \\ a\"quote\".jar"),
        Path.of("/tmp/cache/plain.jar")
      );
    }
  }

  @Test
  void emptyResolutionHasNoExternalArgumentsOrArgfile() {
    var resolution = Resolution.empty();

    assertThat(resolution.isEmpty()).isTrue();
    assertThat(resolution.externalArgs()).isEmpty();
    assertThatCode(resolution::close).doesNotThrowAnyException();
  }

  @Test
  void mergeKeepsTheExternalArgfileAndAppendsTheImageEntries() {
    var external = new Resolution(
      List.of(Path.of("external.jar")),
      List.of("external.module"),
      Path.of("resolve.args")
    );
    var image = new Resolution(List.of(Path.of("image.jar")), List.of("image.module"), null);

    var merged = Resolution.merge(external, image);

    assertThat(merged.modulePath()).containsExactly(Path.of("external.jar"), Path.of("image.jar"));
    assertThat(merged.addModules()).containsExactly("external.module", "image.module");
    assertThat(merged.argfile()).isEqualTo(Path.of("resolve.args"));
  }

  @Test
  void mergeOfNoExternalsCarriesOnlyTheImageEntries() {
    var image = new Resolution(List.of(Path.of("image.jar")), List.of("image.module"), null);

    var merged = Resolution.merge(Resolution.empty(), image);

    assertThat(merged.modulePath()).containsExactly(Path.of("image.jar"));
    assertThat(merged.addModules()).containsExactly("image.module");
    assertThat(merged.argfile()).isNull();
  }

  @Test
  void closeDeletesTheRetainedArgfile() throws Exception {
    var argfile = Files.createFile(this.tempDir.resolve("resolve.args"));
    var resolution = new Resolution(List.of(), List.of("module"), argfile);

    resolution.close();

    assertThat(argfile).doesNotExist();
  }

  @Test
  void closeReportsAnArgfileThatCannotBeDeleted() {
    var argfile = this.tempDir.resolve("missing.args");
    var resolution = new Resolution(List.of(), List.of("module"), argfile);

    assertThatThrownBy(resolution::close)
      .isInstanceOf(UncheckedIOException.class)
      .hasMessage("could not delete the argfile " + argfile);
  }

  @Test
  void parseRejectsAnOptionWithoutItsValue() throws Exception {
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(argfile, "--add-modules\n");

    assertThatThrownBy(() -> Resolution.parse(argfile))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("argfile " + argfile + " lacks --add-modules or its value");
  }

  @Test
  void parseReportsAnUnreadableArgfile() {
    var argfile = this.tempDir.resolve("missing.args");

    assertThatThrownBy(() -> Resolution.parse(argfile))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessage("could not read the argfile " + argfile);
  }
}
