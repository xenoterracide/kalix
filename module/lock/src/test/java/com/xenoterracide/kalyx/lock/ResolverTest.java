// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;

class ResolverTest {

  @Test
  void deletesTheArgfileWhenParsingFailsAfterASuccessfulResolve() {
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "malformed-argfile";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var file = Path.of(args[List.of(args).indexOf("--write-argfile") + 1]);
        argfile.set(file);
        try {
          Files.writeString(file, "--add-modules\norg.junit.jupiter\n");
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
        return 0;
      }
    };
    var resolver = new Resolver(new JigTool(tool));
    var pins = Map.of("m", new BomConstraint("g", "a", "1.0"));

    assertThatThrownBy(() -> resolver.resolve(pins))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("argfile " + argfile.get() + " lacks --module-path or its value");
    assertThat(Files.exists(argfile.get())).isFalse();
  }
}
