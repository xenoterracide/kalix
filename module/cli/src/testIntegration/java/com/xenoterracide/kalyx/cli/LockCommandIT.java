// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.it.SampleProjects;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LockCommandIT {

  @TempDir
  private Path tempDir;

  @Test
  void lockWritesTheSampleProjectsLockPinningTheBomVersion() throws Exception {
    var root = SampleProjects.writeTo(this.tempDir);

    var exit = Main.run(new String[] { "lock", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("kalyx.lock")).isRegularFile();
    var lock = KalyxLock.read(root.resolve("kalyx.lock"));
    assertThat(lock.find("product", "org.apache.commons.lang3")).hasValueSatisfying(pin ->
      assertThat(pin.version()).isEqualTo("3.18.0")
    );
  }
}
