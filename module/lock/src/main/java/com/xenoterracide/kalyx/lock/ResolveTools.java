// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The one jig resolve behind a lock: turns the BOM's pins into their closure's argfile.
 */
final class ResolveTools {

  private ResolveTools() {}

  /**
   * Resolves the pins' compile-time closure into an argfile.
   *
   * @param jig the engine's jig tool
   * @param pins the BOM's pins, module name to constraint
   * @return the argfile jig wrote: the closure's module path and root modules
   * @throws IllegalStateException when jig's resolve exits nonzero, with its output
   * @throws UncheckedIOException when the argfile cannot be written, read, or deleted
   */
  static Argfile resolve(JigTool jig, Map<String, BomConstraint> pins) {
    var args = new ArrayList<String>();
    pins.forEach((module, pin) -> {
      args.add("--add-requires");
      args.add(module + "@" + pin.version());
    });
    args.addAll(List.of("--compile-time", "--resolve-options", "module-path,add-modules"));
    try {
      var argfile = Files.createTempFile("kalyx-resolve-", ".args");
      try {
        args.addAll(List.of("--write-argfile", argfile.toString()));
        var out = new StringWriter();
        var err = new StringWriter();
        var code = jig.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
        if (code != 0) {
          throw new IllegalStateException("jig resolve failed (exit " + code + "):\n" + out + err);
        }
        return Argfile.parse(argfile);
      } finally {
        Files.delete(argfile);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not resolve the BOM closure", e);
    }
  }
}
