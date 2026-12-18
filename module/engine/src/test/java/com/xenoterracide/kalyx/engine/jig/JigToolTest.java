// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class JigToolTest {

  @Test
  void locateFindsTheRequiredModulesProviderAndLooksUpModuleNames() {
    var jig = JigTool.locate();

    assertThat(jig.lookupModule("org.apache.commons", "commons-lang3", "3.18.0")).contains("org.apache.commons.lang3");
  }
}
