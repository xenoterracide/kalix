// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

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

    var parsed = Resolution.parse(argfile);

    assertThat(parsed.modulePath()).containsExactly(Path.of("/cache/one.jar"), Path.of("/cache/two.jar"));
    assertThat(parsed.addModules()).containsExactly("org.junit.jupiter", "org.junit.platform.console");
  }

  @Test
  void parseFailsWhenTheOptionIsMissing() throws Exception {
    var argfile = this.tempDir.resolve("resolve.args");
    Files.writeString(argfile, "--add-modules\norg.junit.jupiter\n");

    assertThatThrownBy(() -> Resolution.parse(argfile))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(argfile.toString())
      .hasMessageContaining("--module-path");
  }

  @Test
  void parseFailsWhenTheFileIsUnreadable() {
    assertThatThrownBy(() -> Resolution.parse(this.tempDir.resolve("no-such.args")))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining("no-such.args");
  }

  @Test
  void emptyHasNoExternalArgumentsAndCloseDoesNothing() {
    var empty = Resolution.empty();

    assertThat(empty.externalArgs()).isEmpty();
    assertThat(empty.isEmpty()).isTrue();
    assertThatCode(empty::close).doesNotThrowAnyException();
  }

  @Test
  void jarForFindsTheModulesPinnedJar() {
    var jar = Path.of("/cache/m-1.0.jar");
    var resolution = new Resolution(List.of(Path.of("/cache/other-1.0.jar"), jar), List.of("m"), null);

    assertThat(resolution.jarFor("m", "1.0")).isEqualTo(jar);
  }

  @Test
  void jarForFailsWhenTheCacheProvidesNoPinnedJar() {
    assertThatThrownBy(() -> Resolution.empty().jarFor("m", "1.0"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("jig's cache provided no jar for module m @1.0");
  }

  @Test
  void joinsTheResolutionBeforeItsExtras() {
    var resolution = new Resolution(
      List.of(Path.of("/cache/one.jar"), Path.of("/cache/two.jar")),
      List.of("org.junit.jupiter", "org.junit.platform.console"),
      null
    );

    assertThat(
      resolution.joinedModulePath(List.of(Path.of("/out/app/classes"), Path.of("/out/lib/classes")))
    ).isEqualTo(
      "/cache/one.jar" +
        File.pathSeparator +
        "/cache/two.jar" +
        File.pathSeparator +
        "/out/app/classes" +
        File.pathSeparator +
        "/out/lib/classes"
    );
    assertThat(resolution.joinedAddModules("com.example.app")).isEqualTo(
      "org.junit.jupiter,org.junit.platform.console,com.example.app"
    );
  }
}
