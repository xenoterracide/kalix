// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.Javac;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.LockedArtifact;
import com.xenoterracide.kalyx.lock.ModuleFacts;
import com.xenoterracide.kalyx.lock.Resolution;
import com.xenoterracide.kalyx.lock.Workspace;
import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * One suite the test verb runs against a module: it patch-compiles the module's test sources,
 * then forks a fresh JVM to run them.
 */
public final class Suite {

  private static final String DEFAULT_NAME = "test";

  private static final String SRC_DIR = "src";

  private static final String TEST_SOURCES = "test/java";

  private static final String PRODUCT_SCOPE = "product";

  private static final String TOOL_MODULE = "org.junit.platform.console";

  private static final String JAVA_SUFFIX = ".java";

  /** the module the fork opens the suite's test packages to, for JUnit's reflection. */
  private static final String OPENS_TARGET = "org.junit.platform.commons";

  private static final String JAVA_BIN = "java";

  private static final String MODULE_SEPARATOR = ",";

  private static final String VALUE_SEPARATOR = "=";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final String ADD_MODULES_OPTION = "--add-modules";

  private static final Logger LOG = LogManager.getLogger();

  private final String name;

  private final Path patchSet;

  private final List<String> reads;

  private final String toolModule;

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
   * Returns the suite's name.
   *
   * @return the suite's Gradle-style camelCase name
   */
  public String name() {
    return this.name;
  }

  /**
   * Returns the suite's test source root.
   *
   * @return the test source root, relative to the project root
   */
  public Path patchSet() {
    return this.patchSet;
  }

  /**
   * Returns the extra modules the patched module must read.
   *
   * @return the unmodifiable reads list
   */
  public List<String> reads() {
    return this.reads;
  }

  /**
   * Returns the tool module the fork runs.
   *
   * @return the JPMS module of the fork's tool
   */
  public String toolModule() {
    return this.toolModule;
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
   * @param dir the module's source directory name under {@code src}
   * @param facts the built module's descriptor facts
   * @param lock the project's lock, whose product-scope pins widen the module's reads
   * @return the module's default suite
   * @throws IllegalStateException when the directory is not named after the module
   */
  public static Suite defaultFor(String dir, ModuleFacts facts, KalyxLock lock) {
    if (!facts.module().equals(dir)) {
      throw new IllegalStateException(
        "src/" +
          dir +
          " declares module " +
          facts.module() +
          ": its suite lives at src/<module>/test/java, so the directory must be named after the module"
      );
    }
    Objects.requireNonNull(lock, "lock");
    var own = Set.copyOf(facts.requires());
    var reads = lock
      .artifacts()
      .stream()
      .filter(pin -> pin.scope().equals(PRODUCT_SCOPE))
      .map(LockedArtifact::module)
      .filter(name -> !own.contains(name))
      .distinct()
      .toList();
    var patchSet = Path.of(SRC_DIR).resolve(facts.module()).resolve(TEST_SOURCES);
    return new Suite(DEFAULT_NAME, patchSet, reads, TOOL_MODULE);
  }

  /**
   * Patch-compiles this suite into its built module, then runs it in a forked JVM. An empty suite
   * returns before the no-framework check, the compile, and the fork.
   *
   * @param workspace the project's workspace
   * @param dir the module's source directory name under {@code src}
   * @param resolution the lock's resolved closure, empty when the lock pins no artifacts
   * @param siblings the module's compiled workspace siblings' output directories
   * @param forkTimeout the bound on the suite fork's lifetime
   * @throws IOException when the suite's sources cannot be walked
   * @throws IllegalStateException when the lock pins no framework or the compile or fork fails
   * @throws java.io.UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  public void run(
    Workspace workspace,
    String dir,
    Resolution resolution,
    List<Path> siblings,
    Duration forkTimeout
  ) throws IOException {
    var patchSet = workspace.root().resolve(this.patchSet);
    var sources = testSources(patchSet);
    if (sources.isEmpty()) {
      // the module's suite is empty: nothing to patch, compile, or fork
      return;
    }
    if (resolution.isEmpty()) {
      throw new IllegalStateException("the lock pins no artifacts: no test framework for " + dir + "'s suite");
    }
    var extra = new ArrayList<Path>();
    extra.add(workspace.classesDir(dir));
    extra.addAll(siblings);
    var modulePath = resolution.joinedModulePath(extra);
    var testClasses = workspace.testClassesDir(dir);
    LOG.info("testing the suite of {}", dir);
    this.patchCompile(dir, patchSet, sources, resolution, modulePath, testClasses);
    this.fork(dir, patchSet, sources, resolution, modulePath, testClasses, forkTimeout);
  }

  private void patchCompile(
    String dir,
    Path patchSet,
    List<Path> sources,
    Resolution resolution,
    String modulePath,
    Path testClasses
  ) {
    var args = new ArrayList<String>();
    args.addAll(resolution.externalArgs());
    args.add(MODULE_PATH_OPTION);
    args.add(modulePath);
    args.add("--patch-module");
    args.add(dir + VALUE_SEPARATOR + patchSet);
    if (!this.reads.isEmpty()) {
      // an empty reads list would emit a malformed --add-reads flag: javac rejects it
      args.add("--add-reads");
      args.add(dir + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, this.reads));
    }
    args.add("-d");
    args.add(testClasses.toString());
    sources.forEach(source -> args.add(source.toString()));
    Javac.locate().run(args, "suite compile");
  }

  private void fork(
    String dir,
    Path patchSet,
    List<Path> sources,
    Resolution resolution,
    String modulePath,
    Path testClasses,
    Duration forkTimeout
  ) {
    var args = new ArrayList<String>();
    args.addAll(resolution.externalArgs());
    args.add(MODULE_PATH_OPTION);
    args.add(modulePath);
    args.add(ADD_MODULES_OPTION);
    args.add(resolution.joinedAddModules(dir));
    args.add("--patch-module");
    args.add(dir + VALUE_SEPARATOR + testClasses);
    if (!this.reads.isEmpty()) {
      // an empty reads list would emit a malformed --add-reads flag: the launcher rejects it
      args.add("--add-reads");
      args.add(dir + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, this.reads));
    }
    testPackages(sources, patchSet).forEach(pkg -> {
      args.add("--add-opens");
      args.add(dir + "/" + pkg + VALUE_SEPARATOR + OPENS_TARGET);
    });
    args.add("-m");
    args.add(this.toolModule);
    args.add("execute");
    args.add("--select-module");
    args.add(dir);
    runJava(args, dir, forkTimeout);
  }

  private static void runJava(List<String> args, String module, Duration timeout) {
    var command = new ArrayList<String>(args.size() + 1);
    command.add(javaBinary().toString());
    command.addAll(args);
    new Fork(command, module, timeout).run();
  }

  private static List<Path> testSources(Path patchSet) throws IOException {
    if (!Files.isDirectory(patchSet)) {
      return List.of();
    }
    try (var files = Files.walk(patchSet)) {
      return files
        .filter(Files::isRegularFile)
        .filter(file -> file.toString().endsWith(JAVA_SUFFIX))
        .sorted()
        .toList();
    }
  }

  private static List<String> testPackages(List<Path> sources, Path patchSet) {
    var packages = new ArrayList<String>();
    for (var source : sources) {
      var parent = patchSet.relativize(source).getParent();
      if (parent != null) {
        packages.add(parent.toString().replace(File.separatorChar, '.'));
      }
    }
    return packages.stream().distinct().toList();
  }

  private static Path javaBinary() {
    var home = ObjectTools.illegalStateNull(System.getProperty("java.home"), "no java.home property");
    return Path.of(home).resolve("bin").resolve(JAVA_BIN);
  }
}
