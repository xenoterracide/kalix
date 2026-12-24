// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.util.List;
import java.util.spi.ToolProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** The engine's gateway to the JDK's Java compiler. */
public final class Javac {

  private final Logger log = LogManager.getLogger(this.getClass());

  private final ToolProvider tool;

  private Javac(ToolProvider tool) {
    this.tool = tool;
  }

  /**
   * Locates the Java compiler in this JVM.
   *
   * @return the Java compiler gateway
   * @throws IllegalStateException when this JVM provides no Java compiler
   */
  public static Javac locate() {
    var tool = ToolProvider.findFirst("javac").orElseThrow(() ->
      new IllegalStateException("no javac ToolProvider on this JVM")
    );
    return new Javac(tool);
  }

  /**
   * Compiles with the given arguments.
   *
   * @param args the compiler arguments
   * @param failureLabel the operation named by a compile failure
   * @throws IllegalStateException when the compiler exits nonzero, with its output
   */
  public void run(List<String> args, String failureLabel) {
    var out = new StringWriter();
    var err = new StringWriter();
    var start = System.nanoTime();
    var code = this.tool.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
    this.log.debug("javac {} in {}", (Object) args, Duration.ofNanos(System.nanoTime() - start));
    if (code != 0) {
      throw new IllegalStateException(failureLabel + " failed (exit " + code + "):\n" + out + err);
    }
  }
}
