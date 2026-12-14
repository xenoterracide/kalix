// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The resolve's output, read back from the argfile jig wrote: the module path and the root
 * modules. javac consumes an argfile wholesale, so the verbs restate both values to append
 * their own entries.
 *
 * @param modulePath the resolution's module path
 * @param addModules the resolution's root modules
 */
record Resolution(String modulePath, String addModules) {
  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final String ADD_MODULES_OPTION = "--add-modules";

  /**
   * Reads the argfile's module path and root modules.
   *
   * @param argfile the argfile jig wrote
   * @return the argfile's raw {@code --module-path} and {@code --add-modules} values
   * @throws IllegalStateException when the argfile lacks an option or its value
   * @throws UncheckedIOException when the argfile cannot be read
   */
  static Resolution of(Path argfile) {
    try {
      var lines = Files.readAllLines(argfile);
      return new Resolution(value(lines, MODULE_PATH_OPTION, argfile), value(lines, ADD_MODULES_OPTION, argfile));
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the argfile " + argfile, e);
    }
  }

  private static String value(List<String> lines, String option, Path file) {
    var index = lines.indexOf(option);
    if (index < 0 || index + 1 >= lines.size()) {
      throw new IllegalStateException("argfile " + file + " lacks " + option + " or its value");
    }
    return lines.get(index + 1);
  }
}
