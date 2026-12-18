// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.util.List;
import java.util.Objects;

/**
 * One workspace module's descriptor facts.
 *
 * @param module the JPMS module name
 * @param requires the names the module's descriptor requires, excluding {@code java.base}
 */
public record ModuleFacts(String module, List<String> requires) {
  /**
   * Validates the components and stores an unmodifiable requires list without {@code java.base}.
   *
   * @param module the JPMS module name
   * @param requires the required module names; {@code java.base} is dropped
   */
  public ModuleFacts(String module, List<String> requires) {
    Objects.requireNonNull(module, "module");
    Objects.requireNonNull(requires, "requires");
    this.module = module;
    // List.copyOf is not redundant: SpotBugs cannot prove Stream.toList() unmodifiable, and the
    // filter has no exclusion for this class — every sibling field copy uses List.copyOf
    this.requires = List.copyOf(
      requires
        .stream()
        .filter(name -> !name.equals("java.base"))
        .toList()
    );
  }
}
