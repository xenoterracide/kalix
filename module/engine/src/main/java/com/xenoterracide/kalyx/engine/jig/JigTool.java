// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.spi.ToolProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The engine's link to the {@code com.netflix:com.netflix.tools.jig} tool module.
 *
 * <p>The engine requires the module at compile time and locates its tool provider through the
 * standard ServiceLoader in the engine's own layer: a jig release that drops the provider or
 * renames the module fails the engine's compile. The exported {@code com.netflix.module} API
 * covers module hashes and a compiler front, none of the engine's tool seams — the resolve,
 * the GAV-to-module lookup, and the {@code <origin>} cache read have no exported types — so
 * those stay on the provider's command surface, pinned by the integration tests.</p>
 */
public final class JigTool {

  private static final String JIG_MODULE = "com.netflix.tools.jig";

  private final Logger log = LogManager.getLogger(this.getClass());

  private final ToolProvider tool;

  JigTool(ToolProvider tool) {
    this.tool = tool;
    this.log.debug("jig's tool provider located: {}", tool.getClass().getTypeName());
  }

  /**
   * Locates jig's tool provider in the engine's own module layer.
   *
   * @return the engine's jig tool
   * @throws IllegalStateException when the required module provides no tool provider
   */
  public static JigTool locate() {
    var tool = ServiceLoader.load(ToolProvider.class)
      .stream()
      .filter(JigTool::isJigProvider)
      .findFirst()
      .map(ServiceLoader.Provider::get)
      .orElseThrow(() -> new IllegalStateException("no ToolProvider provided by module " + JIG_MODULE));
    return new JigTool(tool);
  }

  private static boolean isJigProvider(ServiceLoader.Provider<ToolProvider> provider) {
    return JIG_MODULE.equals(provider.type().getModule().getName());
  }

  /**
   * Runs the tool.
   *
   * @param out the sink for the tool's standard output
   * @param err the sink for the tool's diagnostics
   * @param args the tool arguments
   * @return the tool's exit code
   */
  public int run(PrintWriter out, PrintWriter err, String... args) {
    Objects.requireNonNull(out, "out");
    Objects.requireNonNull(err, "err");
    Objects.requireNonNull(args, "args");
    warmResolverClasses();
    this.log.debug("jig {}", (Object) args);
    return this.tool.run(out, err, args);
  }

  private static void warmResolverClasses() {
    // Jig's cold parallel resolution can deadlock when JPMS class loading and JarFile locks
    // first meet on virtual threads. Load the dump-identified classes before starting that work.
    try {
      Class.forName(
        "com.netflix.tools.jig.internal.org.eclipse.aether.internal.impl.PrioritizedComponents",
        true,
        JigTool.class.getClassLoader()
      );
      Class.forName(
        "com.netflix.tools.jig.internal.org.apache.maven.api.model.Organization",
        true,
        JigTool.class.getClassLoader()
      );
    } catch (ClassNotFoundException e) {
      throw new IllegalStateException("could not load jig's resolver classes", e);
    }
  }

  /**
   * Maps a Maven coordinate to the module name jig locates for it.
   *
   * @param group the Maven group ID
   * @param artifact the Maven artifact ID
   * @param version the artifact version
   * @return the module name, or empty when the lookup exits zero but prints nothing
   * @throws IllegalStateException when the lookup exits nonzero, carrying jig's diagnostics —
   *         the cache-miss and the unknown coordinate read differently there
   */
  public Optional<String> lookupModule(String group, String artifact, String version) {
    Objects.requireNonNull(group, "group");
    Objects.requireNonNull(artifact, "artifact");
    Objects.requireNonNull(version, "version");
    var out = new StringWriter();
    var err = new StringWriter();
    var code = this.run(
      new PrintWriter(out),
      new PrintWriter(err),
      "--lookup-module",
      "pkg:maven/" + group + "/" + artifact + "@" + version
    );
    if (code != 0) {
      throw new IllegalStateException(
        "jig could not map " + group + ":" + artifact + ":" + version + " to a module (exit " + code + "):\n" + err
      );
    }
    var module = out.toString().trim();
    return module.isEmpty() ? Optional.empty() : Optional.of(module);
  }
}
