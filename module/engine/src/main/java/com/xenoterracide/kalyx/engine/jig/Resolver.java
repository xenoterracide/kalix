// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.Closeable;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

  private final RelocationSeed seed;

  /**
   * Binds the resolver to jig and the seed of declared module names.
   *
   * @param jig the engine's jig tool
   * @param seed the relocation seed
   */
  public Resolver(JigTool jig, RelocationSeed seed) {
    this.jig = Objects.requireNonNull(jig, "jig");
    this.seed = Objects.requireNonNull(seed, "seed");
  }

  /**
   * Resolves a BOM's compile-time closure: the pins the running image already loads resolve from
   * the image, and the rest resolve through jig, with each declared external seeding its
   * relocation record first.
   *
   * @param pins the BOM's pins, module name to constraint
   * @param image where the running image already loads modules from
   * @return the resolution, whose argfile the caller must close
   * @throws IllegalStateException when an image pin loads from no jar, or jig's resolve exits
   *         nonzero, with its output
   * @throws UncheckedIOException when the argfile cannot be written, read, or deleted
   */
  public Resolution resolve(Map<String, BomConstraint> pins, ModuleLookup image) {
    Objects.requireNonNull(pins, "pins");
    Objects.requireNonNull(image, "image");
    var partition = Partition.of(pins, image, this.log);
    for (var constraint : partition.externals().values()) {
      if (constraint.moduleName() != null) {
        this.seed.write(constraint);
      }
    }
    var requirements = partition
      .externals()
      .entrySet()
      .stream()
      .map(entry -> entry.getKey() + "@" + entry.getValue().version())
      .toList();
    var external = this.run(requirements, "kalyx-resolve-", "could not resolve the BOM closure");
    return Resolution.merge(external, partition.imageResolution());
  }

  private static Path jarOf(String name, URI location) {
    if (!"file".equals(location.getScheme())) {
      throw new IllegalStateException("module " + name + " loads from " + location + ", not a jar the BOM can pin");
    }
    return Path.of(location);
  }

  private static List<String> resolveArgs(List<String> requirements) {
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

  private Resolution resolve(List<String> args, Path argfile) throws IOException {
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

  private record Partition(List<Path> imageJars, List<String> imageModules, Map<String, BomConstraint> externals) {
    private static Partition of(Map<String, BomConstraint> pins, ModuleLookup image, Logger log) {
      var imageJars = new ArrayList<Path>();
      var imageModules = new ArrayList<String>();
      var externals = new LinkedHashMap<String, BomConstraint>();
      for (var pin : pins.entrySet()) {
        var name = pin.getKey();
        var location = image.locate(name);
        if (location.isPresent()) {
          var jar = jarOf(name, location.orElseThrow());
          log.debug("module {} resolves from the running image at {}", name, jar);
          imageJars.add(jar);
          imageModules.add(name);
        } else {
          externals.put(name, pin.getValue());
        }
      }
      return new Partition(imageJars, imageModules, externals);
    }

    private Resolution imageResolution() {
      return new Resolution(this.imageJars, this.imageModules, null);
    }
  }
}
