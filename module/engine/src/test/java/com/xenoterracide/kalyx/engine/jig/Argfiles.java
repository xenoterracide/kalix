// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Writes the argfiles fake jig tools write, from inside {@code ToolProvider.run}, which cannot
 * throw a checked exception. This is the one place the tests pay for that constraint.
 */
final class Argfiles {

  private Argfiles() {}

  static Path write(List<String> arguments, String content) {
    var file = Path.of(arguments.get(arguments.indexOf("--write-argfile") + 1));
    try {
      Files.writeString(file, content);
    } catch (IOException e) {
      throw new IllegalStateException("could not write the argfile " + file, e);
    }
    return file;
  }

  static Path write(List<String> arguments, Path jar, String module) {
    return write(arguments, "--module-path\n" + jar + "\n--add-modules\n" + module + "\n");
  }
}
