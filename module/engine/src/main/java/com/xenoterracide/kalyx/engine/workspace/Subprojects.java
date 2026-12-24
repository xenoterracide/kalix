// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The workspace's subprojects: the pom's declared list, or the conventional layout's discovery. */
final class Subprojects {

  private static final String MODULE_SOURCES = "src/main/java";

  private static final String MODULE_INFO = "module-info.java";

  private final Path root;

  private final List<String> declared;

  Subprojects(Path root, List<String> declared) {
    this.root = Objects.requireNonNull(root, "root");
    this.declared = List.copyOf(Objects.requireNonNull(declared, "declared"));
  }

  /**
   * Selects the subproject directories.
   *
   * @param context the operation named when no workspace modules exist
   * @return the subproject directories, sorted
   * @throws IOException when the project root cannot be walked
   * @throws IllegalStateException when none exist, a declared subproject is not
   *         root-relative, or a declared subproject lacks sources
   */
  List<Path> dirs(String context) throws IOException {
    return this.declared.isEmpty() ? this.discover(context) : this.declaredDirs();
  }

  private List<Path> declaredDirs() {
    var dirs = new ArrayList<Path>(this.declared.size());
    for (var entry : this.declared) {
      var dir = this.root.resolve(entry).normalize();
      // root-relative form is the contract: an absolute entry, even inside the root,
      // names any directory on disk, and an escaping entry writes outside the project
      if (Path.of(entry).isAbsolute() || !dir.startsWith(this.root)) {
        throw new IllegalStateException("declared subproject " + entry + " is not root-relative");
      }
      if (!hasDescriptor(dir)) {
        throw new IllegalStateException(
          "declared subproject " + entry + " has no module-info.java under " + MODULE_SOURCES
        );
      }
      dirs.add(dir);
    }
    return dirs.stream().sorted().toList();
  }

  /**
   * Discovers subprojects by the conventional layout.
   *
   * <p>Every root-level directory with {@code src/main/java} sources is a subproject; every other
   * root-level directory's children with sources are subprojects one container level deep.</p>
   *
   * @param context the operation named when no workspace modules exist
   * @return the discovered directories, sorted
   * @throws IOException when the project root cannot be walked
   * @throws IllegalStateException when the convention finds no subproject
   */
  private List<Path> discover(String context) throws IOException {
    var found = new ArrayList<Path>();
    List<Path> dirs;
    try (var listed = Files.list(this.root)) {
      dirs = listed.filter(Files::isDirectory).sorted().toList();
    }
    for (var dir : dirs) {
      collect(dir, found);
    }
    if (found.isEmpty()) {
      this.failWithout(context);
    }
    return List.copyOf(found);
  }

  private static void collect(Path dir, List<Path> found) throws IOException {
    if (hasDescriptor(dir)) {
      found.add(dir);
      return;
    }
    try (var children = Files.list(dir)) {
      children.filter(Subprojects::hasDescriptor).sorted().forEach(found::add);
    }
  }

  private void failWithout(String context) {
    throw new IllegalStateException(
      "no module-info.java under " +
        this.root.resolve("*/" + MODULE_SOURCES) +
        " or " +
        this.root.resolve("*/*/" + MODULE_SOURCES) +
        ": no workspace modules to " +
        context
    );
  }

  private static boolean hasDescriptor(Path dir) {
    return Files.isRegularFile(dir.resolve(MODULE_SOURCES).resolve(MODULE_INFO));
  }
}
