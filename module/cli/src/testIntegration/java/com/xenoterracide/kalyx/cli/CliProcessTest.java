// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class CliProcessTest {

  @Test
  void runTimesOutAHungChildAndRetainsItsOutput() {
    var java = ProcessHandle.current().info().command().orElseThrow();
    var command = new ProcessBuilder(
      java,
      "-cp",
      System.getProperty("java.class.path"),
      HangingProcess.class.getName()
    );

    assertThatThrownBy(() -> CliProcess.run(command, Duration.ofMillis(100)))
      .isInstanceOf(IOException.class)
      .hasMessageContaining("timed out")
      .hasMessageContaining("before-timeout");
  }

  public static final class HangingProcess {

    private HangingProcess() {}

    // CHECKSTYLE.OFF: UncommentedMain
    // Self-termination bounds the regression even if CliProcess loses its timeout.
    public static void main(String[] args) throws InterruptedException {
      System.out.println("before-timeout");
      Thread.sleep(Duration.ofSeconds(10));
    }
    // CHECKSTYLE.ON: UncommentedMain
  }
}
