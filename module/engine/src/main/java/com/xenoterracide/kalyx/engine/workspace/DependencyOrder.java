// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The workspace's dependency order: every dependency precedes its dependents. */
final class DependencyOrder {

  private final Map<String, WorkspaceModule> byModule = new HashMap<>();

  private final List<WorkspaceModule> ordered = new ArrayList<>();

  private final Set<String> done = new HashSet<>();

  private final Set<String> chain = new LinkedHashSet<>();

  /**
   * Sorts workspace modules so every dependency precedes its dependents.
   *
   * @param modules the workspace modules
   * @return the modules in dependency order
   * @throws IllegalStateException naming a requires cycle's module chain
   */
  static List<WorkspaceModule> sort(List<WorkspaceModule> modules) {
    var order = new DependencyOrder();
    modules.forEach(module -> order.byModule.put(module.facts().module(), module));
    modules.forEach(order::visit);
    return List.copyOf(order.ordered);
  }

  private void visit(WorkspaceModule module) {
    var name = module.facts().module();
    if (this.done.contains(name)) {
      return;
    }
    if (this.chain.contains(name)) {
      var cycle = String.join(" -> ", this.chain) + " -> " + name;
      throw new IllegalStateException("requires cycle in the workspace: " + cycle);
    }
    this.chain.add(name);
    module
      .facts()
      .requires()
      .forEach(required -> {
        var dependency = this.byModule.get(required);
        if (dependency != null) {
          this.visit(dependency);
        }
      });
    this.chain.remove(name);
    this.done.add(name);
    this.ordered.add(module);
  }
}
