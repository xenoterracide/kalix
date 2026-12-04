// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.DescriptorReader.WorkspaceDescriptor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The workspace's compile order: dependencies before dependents, so every dependent's compile
 * finds its siblings already built.
 */
final class CompileOrder {

  private final Map<String, WorkspaceDescriptor> byModule = new HashMap<>();

  private final List<String> ordered = new ArrayList<>();

  private final Set<String> done = new HashSet<>();

  private final Set<String> chain = new LinkedHashSet<>();

  private CompileOrder() {}

  /**
   * Sorts the workspace's module directories so every dependency's directory precedes its
   * dependents'.
   *
   * <p>Edges are the descriptors' {@code requires} names matched against the modules the
   * workspace declares: a require outside the workspace — the JDK, a BOM module — orders
   * nothing. The engine's descriptor compile rejects cycles before they reach the sort, and the
   * cycle guard keeps this sort from looping no matter what a future reader tolerates: each
   * dependency is visited once, and a revisit on the open chain fails in one line.</p>
   *
   * @param descriptors the workspace's dir-keyed descriptor facts
   * @return the directory names, dependencies first, in the descriptors' own order when no
   *         edges apply
   * @throws IllegalStateException naming the cycle's module chain
   */
  static List<String> dependencyDirs(List<WorkspaceDescriptor> descriptors) {
    var order = new CompileOrder();
    descriptors.forEach(descriptor -> order.byModule.put(descriptor.facts().module(), descriptor));
    descriptors.forEach(order::visit);
    return List.copyOf(order.ordered);
  }

  private void visit(WorkspaceDescriptor descriptor) {
    var module = descriptor.facts().module();
    if (this.done.contains(module)) {
      return;
    }
    if (this.chain.contains(module)) {
      var cycle = String.join(" -> ", this.chain) + " -> " + module;
      throw new IllegalStateException("requires cycle in the workspace: " + cycle);
    }
    this.chain.add(module);
    descriptor
      .facts()
      .requires()
      .forEach(required -> {
        var dependency = this.byModule.get(required);
        if (dependency != null) {
          this.visit(dependency);
        }
      });
    this.chain.remove(module);
    this.done.add(module);
    this.ordered.add(descriptor.dir());
  }
}
