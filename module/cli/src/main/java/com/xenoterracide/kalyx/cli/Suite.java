// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import com.xenoterracide.kalyx.lock.ModuleFacts;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One suite the test verb runs against a module: the patch set to compile and the module-graph
 * edges the patched module's fork needs.
 *
 * @param name the suite's Gradle-style camelCase name, e.g. {@code test}
 * @param patchSet the module's test source root, relative to the project root
 * @param reads the extra modules the patched module must read, carrying leaf modules
 * @param toolModule the JPMS module of the tool the fork runs
 */
public record Suite(String name, Path patchSet, List<String> reads, String toolModule) {
  private static final String DEFAULT_NAME = "test";

  private static final String SRC_DIR = "src";

  private static final String TEST_SOURCES = "test/java";

  private static final String PRODUCT_SCOPE = "product";

  private static final String TOOL_MODULE = "org.junit.platform.console";

  /**
   * Validates the components and stores an unmodifiable reads list.
   *
   * @param name the suite's camelCase name
   * @param patchSet the test source root, relative to the project root
   * @param reads the extra modules the patched module must read
   * @param toolModule the JPMS module of the fork's tool
   */
  public Suite(String name, Path patchSet, List<String> reads, String toolModule) {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(patchSet, "patchSet");
    Objects.requireNonNull(reads, "reads");
    Objects.requireNonNull(toolModule, "toolModule");
    this.name = name;
    this.patchSet = patchSet;
    this.reads = List.copyOf(reads);
    this.toolModule = toolModule;
  }

  /**
   * The whitebox suite of a module: {@code test} names it, its test sources are the patch set,
   * the product-scope pins it does not already require are its reads, and JUnit's console
   * launcher is the tool module.
   *
   * <p>The reads carry leaf modules ({@code org.junit.jupiter.api}, not just the
   * {@code org.junit.jupiter} aggregator): the runtime does not expand implied readability over
   * {@code --add-reads} edges — javac does, and the asymmetry is what the spike proved.</p>
   *
   * @param module the workspace module the suite patches into
   * @param lock the project's lock, whose product-scope pins widen the module's reads
   * @return the module's default suite
   */
  public static Suite defaultFor(ModuleFacts module, KalyxLock lock) {
    Objects.requireNonNull(module, "module");
    Objects.requireNonNull(lock, "lock");
    var own = Set.copyOf(module.requires());
    var reads = lock
      .artifacts()
      .stream()
      .filter(pin -> pin.scope().equals(PRODUCT_SCOPE))
      .map(LockedArtifact::module)
      .filter(name -> !own.contains(name))
      .distinct()
      .toList();
    var patchSet = Path.of(SRC_DIR).resolve(module.module()).resolve(TEST_SOURCES);
    return new Suite(DEFAULT_NAME, patchSet, reads, TOOL_MODULE);
  }
}
