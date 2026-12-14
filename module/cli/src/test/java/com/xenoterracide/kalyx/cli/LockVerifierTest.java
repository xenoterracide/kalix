// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.lock.AdvisoryState;
import com.xenoterracide.kalyx.lock.JigCache;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LockVerifierTest {

  @TempDir
  private Path tempDir;

  @Test
  void verifyThrowsNamingTheArtifactWhenItsFileNoLongerDigestsToThePin() throws IOException {
    var modulesRoot = this.tempDir.resolve("modules");
    cachedFixture(modulesRoot, "tampered");
    var lock = new KalyxLock(List.of(pin(sha256("locked"))));

    assertThatThrownBy(() -> new LockVerifier(new JigCache(modulesRoot)).verify(lock))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("com.example.fixture:fixture-api:1.0.0");
  }

  @Test
  void verifyPassesWhenEveryPinStillDigestsToItsPinnedSha256() throws IOException {
    var modulesRoot = this.tempDir.resolve("modules");
    cachedFixture(modulesRoot, "locked");
    var lock = new KalyxLock(List.of(pin(sha256("locked"))));

    assertThatCode(() -> new LockVerifier(new JigCache(modulesRoot)).verify(lock)).doesNotThrowAnyException();
  }

  @Test
  void readLockThrowsMissingLockNamingTheFixWhenTheLockFileIsAbsent() {
    assertThatThrownBy(() -> LockVerifier.readLock(this.tempDir.resolve("kalyx.lock")))
      .isInstanceOf(LockVerifier.MissingLockException.class)
      .hasMessage("kalyx.lock missing or unreadable; run lock");
  }

  @Test
  void readLockThrowsMissingLockNamingTheFixWhenTheLockFileIsMalformed() throws IOException {
    var lockFile = this.tempDir.resolve("kalyx.lock");
    Files.writeString(lockFile, "not a lock");

    assertThatThrownBy(() -> LockVerifier.readLock(lockFile))
      .isInstanceOf(LockVerifier.MissingLockException.class)
      .hasMessage("kalyx.lock missing or unreadable; run lock");
  }

  private static Path cachedFixture(Path modulesRoot, String bytes) throws IOException {
    var jar = modulesRoot.resolve("com/example/com.example.fixture.api/1.0.0/com.example.fixture.api-1.0.0.jar");
    Files.createDirectories(jar.getParent());
    Files.writeString(jar, bytes);
    return jar;
  }

  private static LockedArtifact pin(String sha256) {
    return new LockedArtifact(
      "product",
      "com.example.fixture.api",
      "com.example.fixture",
      "fixture-api",
      "1.0.0",
      sha256,
      "",
      AdvisoryState.OK
    );
  }

  private static String sha256(String bytes) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(bytes.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("no SHA-256 on this JVM", e);
    }
  }
}
