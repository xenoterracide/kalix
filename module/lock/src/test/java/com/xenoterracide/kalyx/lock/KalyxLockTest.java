// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KalyxLockTest {

  private static final LockedArtifact COMPILE_PIN = new LockedArtifact(
    "compile",
    "org.apache.commons.lang3",
    "org.apache.commons",
    "commons-lang3",
    "3.18.0",
    "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2",
    "",
    AdvisoryState.OK
  );

  private static final LockedArtifact TEST_PIN = new LockedArtifact(
    "test",
    "org.apache.commons.lang3",
    "org.apache.commons",
    "commons-lang3",
    "3.17.0",
    "0f1e2d3c4b5a0f1e2d3c4b5a0f1e2d3c4b5a0f1e2d3c4b5a0f1e2d3c4b5a0f1e",
    "0x1234567890ABCDEF",
    AdvisoryState.IGNORED
  );

  @TempDir
  private Path tempDir;

  @Test
  void roundTripPreservesBothScopedPins() {
    var lock = new KalyxLock(List.of(COMPILE_PIN, TEST_PIN));
    var file = this.tempDir.resolve("kalyx.lock");

    lock.write(file);
    var roundTripped = KalyxLock.read(file);

    assertThat(roundTripped).isEqualTo(lock);
    assertThat(roundTripped.artifacts()).containsExactly(COMPILE_PIN, TEST_PIN);
  }

  @Test
  void writeEmitsPinnedKeysAsPrettyJsonEndingInNewline() throws Exception {
    var file = this.tempDir.resolve("kalyx.lock");

    new KalyxLock(List.of(COMPILE_PIN, TEST_PIN)).write(file);

    var json = Files.readString(file);
    assertThat(json).startsWith("{\n").endsWith("}\n");
    assertThat(json).contains("\"scope\"", "\"module\"", "\"group\"");
    assertThat(json).contains("\"artifact\"", "\"version\"", "\"sha256\"");
    assertThat(json).contains("\"keyId\"", "\"advisory\"");
    assertThat(json).containsPattern("\"keyId\"\\s*:\\s*\"\"");
  }

  @Test
  void findReturnsEachScopesOwnPin() {
    var lock = new KalyxLock(List.of(COMPILE_PIN, TEST_PIN));

    assertThat(lock.find("compile", "org.apache.commons.lang3")).contains(COMPILE_PIN);
    assertThat(lock.find("test", "org.apache.commons.lang3")).contains(TEST_PIN);
    assertThat(lock.find("compile", "org.junit.jupiter")).isEmpty();
  }

  @Test
  void readFailsNamingTheFileOnUnknownKey() throws Exception {
    var file = this.tempDir.resolve("kalyx.lock");
    Files.writeString(
      file,
      """
      {
        "artifacts" : [ {
          "scope" : "compile",
          "module" : "org.apache.commons.lang3",
          "group" : "org.apache.commons",
          "artifact" : "commons-lang3",
          "version" : "3.18.0",
          "sha256" : "a1b2",
          "keyId" : "",
          "advisory" : "OK",
          "signature" : "not a pinned key"
        } ]
      }
      """
    );

    assertThatThrownBy(() -> KalyxLock.read(file))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(file.toString());
  }

  @Test
  void readFailsNamingTheFileOnMalformedJson() throws Exception {
    var file = this.tempDir.resolve("kalyx.lock");
    Files.writeString(file, "{ not json");

    assertThatThrownBy(() -> KalyxLock.read(file))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(file.toString());
  }

  @Test
  void readFailsNamingTheFileWhenMissing() {
    var file = this.tempDir.resolve("kalyx.lock");

    assertThatThrownBy(() -> KalyxLock.read(file))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining(file.toString());
  }

  @Test
  void writeFailsNamingTheFileWhenUnwritable() {
    var lock = new KalyxLock(List.of(COMPILE_PIN));

    assertThatThrownBy(() -> lock.write(this.tempDir))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining(this.tempDir.toString());
  }
}
