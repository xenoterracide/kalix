// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.lock.JigTool;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class TestVerbTest {

  @Test
  void constructorRejectsAForkTimeoutThatIsNotPositive() {
    assertThatThrownBy(() -> new TestVerb(Path.of("/nonexistent"), JigTool.locate(), Duration.ZERO))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("forkTimeout")
      .hasMessageContaining("positive");
    assertThatThrownBy(() -> new TestVerb(Path.of("/nonexistent"), JigTool.locate(), Duration.ofSeconds(-1)))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("forkTimeout")
      .hasMessageContaining("positive");
  }

  @Test
  void constructorRejectsANullForkTimeout() {
    assertThatThrownBy(() -> new TestVerb(Path.of("/nonexistent"), JigTool.locate(), null))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("forkTimeout");
  }
}
