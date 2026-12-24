// SPDX-FileCopyrightText: 2026 Caleb Cushing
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
   * Resolves the BOM closure without reading or writing a lock, keeping the BOM beside it.
   *
   * @param projectRoot the project root holding {@code .config/klx/pom.xml}
   * @return the open resolved project
   */
  public ResolvedProject plan(Path projectRoot) {
    Objects.requireNonNull(projectRoot, "projectRoot");
    var bom = ProjectPom.read(projectRoot.resolve(BOM_POM));
    return new ResolvedProject(bom, new Resolver(this.jig).resolve(bom.pins(this.jig)));
  }

  /**
   * Resolves the BOM closure without reading or writing a lock.
   *
   * @param projectRoot the project root holding {@code .config/klx/pom.xml}
   * @return the open resolution
   */
  public Resolution resolve(Path projectRoot) {
    return this.plan(projectRoot).resolution();
  }

  /**
   * The resolved project: the BOM beside the resolution it selected.
   *
   * @param bom the project's BOM
   * @param resolution the open resolution of the BOM's closure
   */
  public record ResolvedProject(ProjectPom bom, Resolution resolution) implements AutoCloseable {
    /**
     * Validates the components.
     *
     * @param bom the project's BOM
     * @param resolution the open resolution of the BOM's closure
     */
    public ResolvedProject {
      Objects.requireNonNull(bom, "bom");
      Objects.requireNonNull(resolution, "resolution");
    }

    /** Closes the resolution. */
    @Override
    public void close() {
      this.resolution.close();
    }
  }
}
