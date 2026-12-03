// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.spi.ToolProvider;

/**
 * The runtime bridge to the {@code com.netflix:com.netflix.tools.jig} tool jar.
 *
 * <p>The engine never requires jig at compile time; the jar rides the runtime class path and this
 * class builds a private module layer over it, service-loading the tool provider named
 * {@code jig} (the name is pinned by the spike that proved the recipe).</p>
 */
public final class JigTool {

  private static final String JIG_MODULE = "com.netflix.tools.jig";

  private static final String JIG_JAR_PREFIX = "com.netflix.tools.jig-";

  private static final String PROVIDER_NAME = "jig";

  private final ToolProvider tool;

  private JigTool(ToolProvider tool) {
    this.tool = tool;
  }

  /**
   * Locates the jig jar on the runtime search paths and bridges to its tool provider.
   *
   * @return the bridged tool
   * @throws IllegalStateException when the jar is not on the runtime class path or module path, or
   *         the jar provides no tool named {@code jig}
   */
  public static JigTool locate() {
    var jar = findJigJar();
    var finder = ModuleFinder.of(jar);
    var configuration = ModuleLayer.boot()
      .configuration()
      .resolveAndBind(finder, ModuleFinder.of(), Set.of(JIG_MODULE));
    var layer = ModuleLayer.defineModulesWithOneLoader(
      configuration,
      List.of(ModuleLayer.boot()),
      ClassLoader.getPlatformClassLoader()
    ).layer();
    return ServiceLoader.load(layer, ToolProvider.class)
      .stream()
      .map(ServiceLoader.Provider::get)
      .filter(tool -> tool.name().equals(PROVIDER_NAME))
      .map(JigTool::new)
      .findFirst()
      .orElseThrow(() -> new IllegalStateException("no ToolProvider named '" + PROVIDER_NAME + "' in " + jar));
  }

  private static Path findJigJar() {
    var runtimePaths =
      System.getProperty("java.class.path", "") + File.pathSeparator + System.getProperty("jdk.module.path", "");
    return Arrays.stream(runtimePaths.split(File.pathSeparator))
      .map(Path::of)
      .filter(Files::isRegularFile)
      .filter(JigTool::isJigJar)
      .findFirst()
      .orElseThrow(() ->
        new IllegalStateException("no " + JIG_JAR_PREFIX + "*.jar on the runtime class path or module path")
      );
  }

  private static boolean isJigJar(Path path) {
    var fileName = path.getFileName();
    return fileName != null && fileName.toString().startsWith(JIG_JAR_PREFIX);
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
    return this.tool.run(out, err, args);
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
