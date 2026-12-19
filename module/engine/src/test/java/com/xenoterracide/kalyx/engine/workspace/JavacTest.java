// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavacTest {

  @TempDir
  private Path tempDir;

  @Test
  void runCompilesTheSource() throws Exception {
    var source = this.tempDir.resolve("Hello.java");
    Files.writeString(source, "public final class Hello {}\n");

    Javac.locate().run(List.of("-d", this.tempDir.toString(), source.toString()), "build compile");

    assertThat(Files.exists(this.tempDir.resolve("Hello.class"))).isTrue();
  }

  @Test
  void runFailsWithTheLabelAndCompilerOutput() {
    assertThatThrownBy(() -> Javac.locate().run(List.of("--no-such-flag"), "descriptor compile"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageStartingWith("descriptor compile failed (exit ")
      .hasMessageContaining("):\n");
  }
}
