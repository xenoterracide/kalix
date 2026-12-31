// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.engine.jig.JigTool;
import com.xenoterracide.kalyx.engine.jig.RelocationSeed;
import com.xenoterracide.kalyx.engine.lock.ResolutionPlan;
import com.xenoterracide.kalyx.engine.workspace.Workspace;
import java.nio.file.Path;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The project builder: it resolves the project's BOM and compiles its workspace.
 *
 * <p>An instance is one invocation: the input is immutable from construction, and every failure
 * is a {@link RuntimeException} for the one CLI boundary to report.</p>
 */
final class ProjectBuilder {

  private final Logger log = LogManager.getLogger(this.getClass());

  private final Path root;

  private final JigTool jig;

  /**
   * Binds the builder to a project root and jig.
   *
   * @param root the project root, the builder's one input
   * @param jig the engine's jig tool
   */
  ProjectBuilder(Path root, JigTool jig) {
    this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Builds the project: jig resolves the BOM at {@code <root>/.config/klx/pom.xml}, and the
   * workspace compiles the BOM's declared subprojects — or, when the pom declares none, the ones
   * the conventional layout discovers — each by direct listing into
   * {@code <root>/out/<subproject>/classes}.
   *
   * @throws IllegalStateException when the project cannot be built
   * @throws java.io.UncheckedIOException when the workspace cannot be walked
   */
  void execute() {
    this.log.info("building {}", this.root);
    try (var plan = new ResolutionPlan(this.jig, RelocationSeed.inTheDefaultCache()).plan(this.root)) {
      new Workspace(this.root, plan.bom().subprojects()).compileAll(plan.resolution());
    }
  }
}
