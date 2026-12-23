// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.internal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** File-tree operations on directories the engine owns. */
public final class FileTrees {

  private FileTrees() {}

  /**
   * Deletes a directory and everything under it, children first.
   *
   * @param root the directory tree to delete
   * @throws IOException when the walk or any delete fails
   */
  public static void deleteRecursively(Path root) throws IOException {
    try (var files = Files.walk(root)) {
      for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }
}
