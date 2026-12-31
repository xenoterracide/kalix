// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.net.URI;
import java.util.Optional;

/**
 * Where a module name is already loaded from: the seam between the resolver and the JVM's own
 * module layers.
 */
@FunctionalInterface
public interface ModuleLookup {
  /**
   * Locates a loaded module.
   *
   * @param name the module name
   * @return the URI the module loads from, or empty when nothing loads it
   */
  Optional<URI> locate(String name);

  /**
   * Looks modules up in the running image's boot layer.
   *
   * @return the lookup bound to the boot layer
   */
  static ModuleLookup inTheBootLayer() {
    var configuration = ModuleLayer.boot().configuration();
    return name -> configuration.findModule(name).flatMap(module -> module.reference().location());
  }
}
