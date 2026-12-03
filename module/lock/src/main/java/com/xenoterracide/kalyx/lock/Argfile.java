// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The argfile jig writes for a resolve: the closure's module path and root modules.
 *
 * @param modulePath the jars of the resolved closure
 * @param addModules the closure's root modules
 */
record Argfile(List<Path> modulePath, List<String> addModules) {
  private static final Pattern PATH_SEPARATOR = Pattern.compile(Pattern.quote(File.pathSeparator));

  private static final Pattern MODULE_SEPARATOR = Pattern.compile(",");

  /**
   * Stores unmodifiable copies of the components.
   *
   * @param modulePath the jars of the resolved closure
   * @param addModules the closure's root modules
   */
  Argfile(List<Path> modulePath, List<String> addModules) {
    Objects.requireNonNull(modulePath, "modulePath");
    Objects.requireNonNull(addModules, "addModules");
    this.modulePath = List.copyOf(modulePath);
    this.addModules = List.copyOf(addModules);
  }

  /**
   * The argfile of an empty resolve.
   *
   * @return an argfile with no modules
   */
  static Argfile empty() {
    return new Argfile(List.of(), List.of());
  }

  /**
   * Parses the argfile jig resolved: a {@code --module-path} value line and an
   * {@code --add-modules} value line.
   *
   * @param file the argfile jig wrote
   * @return the resolved module path and root modules
   * @throws IllegalStateException when the argfile lacks an option or its value
   * @throws UncheckedIOException when the argfile cannot be read
   */
  static Argfile parse(Path file) {
    Objects.requireNonNull(file, "file");
    try {
      var lines = Files.readAllLines(file);
      var modules = value(lines, "--add-modules", file);
      return new Argfile(paths(value(lines, "--module-path", file)), List.of(MODULE_SEPARATOR.split(modules, -1)));
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the argfile " + file, e);
    }
  }

  private static String value(List<String> lines, String option, Path file) {
    var index = lines.indexOf(option);
    if (index < 0 || index + 1 >= lines.size()) {
      throw new IllegalStateException("argfile " + file + " lacks " + option + " or its value");
    }
    return lines.get(index + 1);
  }

  private static List<Path> paths(String joined) {
    var entries = new ArrayList<Path>();
    for (var entry : PATH_SEPARATOR.split(joined, -1)) {
      entries.add(Path.of(entry));
    }
    return List.copyOf(entries);
  }
}
