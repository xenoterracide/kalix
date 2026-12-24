// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * A workspace module and the sources its compile runs.
 *
 * @param module the module to compile
 * @param sources the module's production sources, descriptor first
 */
record ModuleSources(WorkspaceModule module, List<Path> sources) {
  /**
   * Validates the components.
   *
   * @param module the module to compile
   * @param sources the module's production sources, descriptor first
   */
  ModuleSources {
    Objects.requireNonNull(module, "module");
    Objects.requireNonNull(sources, "sources");
  }
}
