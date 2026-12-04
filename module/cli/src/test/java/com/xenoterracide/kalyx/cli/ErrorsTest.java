// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ErrorsTest {

  @Test
  void linePrefixesTheFailuresMessageWithKalyx() {
    assertThat(Errors.line(new IllegalStateException("the suite failed"))).isEqualTo("kalyx: the suite failed");
  }

  @Test
  void lineFallsBackToTheClassNameWhenTheMessageIsNull() {
    assertThat(Errors.line(new IllegalStateException())).isEqualTo("kalyx: IllegalStateException");
  }
}
