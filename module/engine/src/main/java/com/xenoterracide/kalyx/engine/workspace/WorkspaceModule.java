// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.nio.file.Path;
import java.util.Objects;

/**
 * One workspace module's source directory and descriptor facts.
 *
 * @param dir the subproject's root-relative directory path
 * @param sourceRoot the subproject's {@code src/main/java} directory
 * @param facts the module's descriptor facts
 */
public record WorkspaceModule(String dir, Path sourceRoot, ModuleFacts facts) {
  /**
   * Validates the components.
   *
   * @param dir the subproject's root-relative directory path
   * @param sourceRoot the subproject's {@code src/main/java} directory
   * @param facts the module's descriptor facts
   */
  public WorkspaceModule {
    Objects.requireNonNull(dir, "dir");
    Objects.requireNonNull(sourceRoot, "sourceRoot");
    Objects.requireNonNull(facts, "facts");
  }

  /**
   * Returns the module's descriptor source.
   *
   * @return {@code sourceRoot/module-info.java}
   */
  public Path descriptor() {
    return this.sourceRoot.resolve("module-info.java");
  }
}
