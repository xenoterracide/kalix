// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.lock;

import com.xenoterracide.kalyx.engine.jig.JigTool;
import com.xenoterracide.kalyx.engine.jig.Resolution;
import com.xenoterracide.kalyx.engine.jig.Resolver;
import java.nio.file.Path;
import java.util.Objects;

/** Selects the artifacts a verb resolves. */
public final class ResolutionPlan {

  private static final String BOM_POM = ".config/klx/pom.xml";

  private final JigTool jig;

  /**
   * Binds the plan to jig.
   *
   * @param jig the engine's jig tool
   */
  public ResolutionPlan(JigTool jig) {
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Resolves the BOM closure without reading or writing a lock.
   *
   * @param projectRoot the project root holding {@code .config/klx/pom.xml}
   * @return the open resolution
   */
  public Resolution resolve(Path projectRoot) {
    Objects.requireNonNull(projectRoot, "projectRoot");
    var pins = Bom.read(projectRoot.resolve(BOM_POM)).pins(this.jig);
    return new Resolver(this.jig).resolve(pins);
  }
}
