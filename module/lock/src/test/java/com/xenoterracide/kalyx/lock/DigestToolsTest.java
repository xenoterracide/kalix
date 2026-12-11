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

class DigestToolsTest {

  @TempDir
  private Path tempDir;

  @Test
  void sha256DigestsAFileToLowercaseHex() throws Exception {
    var file = this.tempDir.resolve("artifact.jar");
    Files.writeString(file, "abc");

    assertThat(DigestTools.sha256(file))
      .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
      .matches("[0-9a-f]{64}");
  }

  @Test
  void sha256FailsWhenTheFileIsUnreadable() {
    assertThatThrownBy(() -> DigestTools.sha256(this.tempDir.resolve("no-such.jar")))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining("no-such.jar");
  }
}
