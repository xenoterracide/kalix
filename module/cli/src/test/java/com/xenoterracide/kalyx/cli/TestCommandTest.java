// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TestCommandTest {

  @Test
  void runRejectsAForkTimeoutThatIsNotPositive() {
    assertThatThrownBy(() -> TestCommand.run(new String[] { "test", "/nonexistent" }, Duration.ZERO))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("forkTimeout")
      .hasMessageContaining("positive");
    assertThatThrownBy(() -> TestCommand.run(new String[] { "test", "/nonexistent" }, Duration.ofSeconds(-1)))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("forkTimeout")
      .hasMessageContaining("positive");
  }
}
