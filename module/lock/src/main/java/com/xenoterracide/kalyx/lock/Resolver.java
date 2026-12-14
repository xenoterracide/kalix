// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Resolves pinned modules through jig, retaining the argfile until the resolution closes.
 */
public final class Resolver {

  private static final Logger LOG = LogManager.getLogger();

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

  /**
   * Resolves a lock's compile-time closure.
   *
   * @param pins the lock's pinned artifacts
   * @return the resolution, whose argfile the caller must close
   * @throws IllegalStateException when jig's resolve exits nonzero, with its output
   * @throws UncheckedIOException when the argfile cannot be written, read, or deleted
   */
  public Resolution resolve(List<LockedArtifact> pins) {
    var requirements = pins
      .stream()
      .map(pin -> pin.module() + "@" + pin.version())
      .toList();
    return this.run(requirements, "kalyx-build-", "could not resolve the lock's closure");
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

  private static Resolution parse(Path argfile) {
    try {
      return Resolution.parse(argfile);
    } catch (IllegalStateException e) {
      deleteAfterParseFailure(argfile, e);
      throw e;
    } catch (UncheckedIOException e) {
      deleteAfterParseFailure(argfile, e);
      throw e;
    } catch (InvalidPathException e) {
      deleteAfterParseFailure(argfile, e);
      throw e;
    } catch (SecurityException e) {
      deleteAfterParseFailure(argfile, e);
      throw e;
    }
  }

  private static void deleteAfterParseFailure(Path argfile, Exception failure) {
    try {
      Files.delete(argfile);
    } catch (IOException | SecurityException cleanup) {
      failure.addSuppressed(cleanup);
    }
  }

  private Resolution run(List<String> requirements, String tempPrefix, String failureMessage) {
    if (requirements.isEmpty()) {
      return Resolution.empty();
    }
    LOG.debug("resolving the closure of the pins {}", requirements);
    var args = resolveArgs(requirements);
    try {
      var argfile = Files.createTempFile(tempPrefix, ".args");
      args.addAll(List.of("--write-argfile", argfile.toString()));
      var out = new StringWriter();
      var err = new StringWriter();
      var code = this.jig.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
      if (code != 0) {
        Files.delete(argfile);
        throw new IllegalStateException("jig resolve failed (exit " + code + "):\n" + out + err);
      }
      var resolved = parse(argfile);
      LOG.debug("the closure resolves {} root modules", resolved.addModules().size());
      return resolved;
    } catch (IOException e) {
      throw new UncheckedIOException(failureMessage, e);
    }
  }
}
