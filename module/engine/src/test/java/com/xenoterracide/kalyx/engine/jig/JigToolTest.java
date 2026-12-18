// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.PrintWriter;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;

class JigToolTest {

  @Test
  void locateFindsTheRequiredModulesProviderAndLooksUpModuleNames() {
    var jig = JigTool.locate();

    assertThat(jig.lookupModule("org.apache.commons", "commons-lang3", "3.18.0")).contains("org.apache.commons.lang3");
  }

  @Test
  void lookupModuleReturnsEmptyWhenJigPrintsNoModule() {
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "empty-lookup";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        return 0;
      }
    };

    assertThat(new JigTool(tool).lookupModule("g", "a", "1")).isEmpty();
  }

  @Test
  void lookupModuleFailsWithJigDiagnostics() {
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "failed-lookup";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        err.print("missing artifact");
        return 2;
      }
    };

    assertThatThrownBy(() -> new JigTool(tool).lookupModule("g", "a", "1"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("jig could not map g:a:1 to a module (exit 2):\nmissing artifact");
  }
}
