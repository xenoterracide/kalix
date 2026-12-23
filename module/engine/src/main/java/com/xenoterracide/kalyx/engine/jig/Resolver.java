// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.Closeable;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Resolves pinned modules through jig, retaining the argfile until the resolution closes.
 */
public final class Resolver {

  private final Logger log = LogManager.getLogger(this.getClass());

  private final JigTool jig;

  /**
   * Binds the resolver to jig.
   *
   * @param jig the engine's jig tool
   */
  public Resolver(JigTool jig) {
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Resolves a BOM's compile-time closure.
   *
   * @param pins the BOM's pins, module name to constraint
   * @return the resolution, whose argfile the caller must close
   * @throws IllegalStateException when jig's resolve exits nonzero, with its output
   * @throws UncheckedIOException when the argfile cannot be written, read, or deleted
   */
  public Resolution resolve(Map<String, BomConstraint> pins) {
    var requirements = pins
      .entrySet()
      .stream()
      .map(entry -> entry.getKey() + "@" + entry.getValue().version())
      .toList();
    return this.run(requirements, "kalyx-resolve-", "could not resolve the BOM closure");
  }

  private static ArrayList<String> resolveArgs(List<String> requirements) {
    var args = new ArrayList<String>();
    for (var requirement : requirements) {
      args.add("--add-requires");
      args.add(requirement);
    }
    args.addAll(List.of("--compile-time", "--resolve-options", "module-path,add-modules"));
    return args;
  }

  private Resolution run(List<String> requirements, String tempPrefix, String failureMessage) {
    if (requirements.isEmpty()) {
      return Resolution.empty();
    }
    this.log.debug("resolving the closure of the pins {}", requirements);
    var args = resolveArgs(requirements);
    try {
      var argfile = Files.createTempFile(tempPrefix, ".args");
      return this.resolve(args, argfile);
    } catch (IOException e) {
      throw new UncheckedIOException(failureMessage, e);
    }
  }

  private Resolution resolve(ArrayList<String> args, Path argfile) throws IOException {
    var retainArgfile = new AtomicBoolean();
    try (
      var cleanup = (Closeable) () -> {
        if (!retainArgfile.get()) {
          Files.delete(argfile);
        }
      }
    ) {
      args.addAll(List.of("--write-argfile", argfile.toString()));
      var out = new StringWriter();
      var err = new StringWriter();
      var code = this.jig.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
      if (code != 0) {
        throw new IllegalStateException("jig resolve failed (exit " + code + "):\n" + out + err);
      }
      var resolved = Resolution.parse(argfile);
      this.log.debug("the closure resolves {} root modules", resolved.addModules().size());
      retainArgfile.set(true);
      return resolved;
    }
  }
}
