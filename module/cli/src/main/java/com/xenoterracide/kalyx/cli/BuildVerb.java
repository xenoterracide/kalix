// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.DescriptorTools;
import com.xenoterracide.kalyx.lock.Javac;
import com.xenoterracide.kalyx.lock.JigCache;
import com.xenoterracide.kalyx.lock.JigTool;
import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.Resolution;
import com.xenoterracide.kalyx.lock.Resolver;
import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The build verb's engine: it verifies the project's lock, resolves its closure, and compiles
 * every module.
 *
 * <p>An instance is one invocation: the input is immutable from construction, and every failure
 * is a {@link RuntimeException} for the one CLI boundary to report.</p>
 */
final class BuildVerb {

  private static final String LOCK_FILE = "kalyx.lock";

  private static final String SRC_DIR = "src";

  private static final String MAIN_SOURCES = "main/java";

  private static final String MODULE_INFO = "module-info.java";

  private static final String JAVA_SUFFIX = ".java";

  private static final String OUT_DIR = "out";

  private static final String CLASSES_DIR = "classes";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final Logger LOG = LogManager.getLogger();

  private final Path root;

  private final JigTool jig;

  /**
   * Binds the verb to a project root and jig.
   *
   * @param root the project root, the verb's one input
   * @param jig the engine's jig tool
   */
  BuildVerb(Path root, JigTool jig) {
    this.root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    this.jig = Objects.requireNonNull(jig, "jig");
  }

  /**
   * Builds the project: the lock is verified against its pinned files, jig resolves the
   * closure's argfile, and each module's sources compile by direct listing into
   * {@code <root>/out/<module>/classes}.
   *
   * @throws IllegalStateException when the project cannot be built
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  void execute() {
    LOG.info("building {}", this.root);
    var lock = LockVerifier.readLock(this.root.resolve(LOCK_FILE));
    new LockVerifier(JigCache.atUserDefault()).verify(lock);
    this.build(lock);
  }

  private void build(KalyxLock lock) {
    try (var resolution = new Resolver(this.jig).resolve(lock.artifacts())) {
      compile(this.root, resolution);
    }
  }

  /**
   * Compiles every workspace module, its sources listed directly, dependencies before
   * dependents.
   *
   * <p>Production args never carry {@code --patch-module} or {@code --add-reads} — those are the
   * test seam's tools — and never {@code --module-source-path}, which nests a module directory
   * into the output and breaks the expected
   * {@code out/<module>/classes/module-info.class} layout. A dependent's compile sees its
   * already-compiled siblings' output directories on the module path: output directories carry
   * compiled classes, no source, so the invariant stands. The order comes from the workspace's
   * own descriptor requires, read once up front — a requires cycle fails in one line.</p>
   *
   * @param root the project root holding {@code src/<module>/main/java}
   * @param resolution the resolved closure, whose argfile and module path the compile uses
   * @throws IllegalStateException when a workspace declares no modules, a requires cycle forms,
   *         or a compile fails
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  private static void compile(Path root, Resolution resolution) {
    try {
      var externalArgs = resolution.externalArgs();
      var byDir = new HashMap<String, WorkspaceModule>();
      workspaceModules(root).forEach(module -> byDir.put(module.name(), module));
      var compiled = new ArrayList<Path>();
      for (var dir : CompileOrder.dependencyDirs(DescriptorTools.readWorkspace(root, List.of()))) {
        var module = Objects.requireNonNull(byDir.get(dir), "no sources for src/" + dir);
        compileModule(root, externalArgs, module, compiled, resolution);
        compiled.add(root.resolve(OUT_DIR).resolve(dir).resolve(CLASSES_DIR));
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not compile the workspace of " + root, e);
    }
  }

  private static void compileModule(
    Path root,
    List<String> externalArgs,
    WorkspaceModule module,
    List<Path> siblings,
    Resolution resolution
  ) {
    var args = new ArrayList<String>(externalArgs);
    appendModulePath(args, resolution, siblings);
    args.add("-d");
    args.add(root.resolve(OUT_DIR).resolve(module.name()).resolve(CLASSES_DIR).toString());
    module.sources().forEach(source -> args.add(source.toString()));
    Javac.locate().run(args, "build compile");
  }

  /**
   * Appends the compile's module path: the resolution's jars restated, then the already-compiled
   * siblings' output directories. The command line's value wins over the argfile's own, the
   * shape the test seam's patch compile proved.
   *
   * @param args the compile options being built
   * @param resolution the resolution's module path, empty when the lock pins no artifacts
   * @param siblings the already-compiled siblings' output directories
   */
  private static void appendModulePath(List<String> args, Resolution resolution, List<Path> siblings) {
    if (resolution.isEmpty() && siblings.isEmpty()) {
      return;
    }
    args.add(MODULE_PATH_OPTION);
    args.add(resolution.joinedModulePath(siblings));
  }

  private static List<WorkspaceModule> workspaceModules(Path root) throws IOException {
    var src = root.resolve(SRC_DIR);
    if (!Files.isDirectory(src)) {
      throw new IllegalStateException("no src directory at " + src + ": no workspace modules to build");
    }
    List<Path> moduleDirs;
    try (var dirs = Files.list(src)) {
      moduleDirs = dirs
        .filter(Files::isDirectory)
        .filter(dir -> Files.isRegularFile(dir.resolve(MAIN_SOURCES).resolve(MODULE_INFO)))
        .sorted()
        .toList();
    }
    if (moduleDirs.isEmpty()) {
      throw new IllegalStateException("no module-info.java under " + src.resolve("*/main/java"));
    }
    var modules = new ArrayList<WorkspaceModule>(moduleDirs.size());
    for (var dir : moduleDirs) {
      modules.add(readModule(dir.resolve(MAIN_SOURCES), nameOf(dir)));
    }
    return List.copyOf(modules);
  }

  private static WorkspaceModule readModule(Path sourceRoot, String name) throws IOException {
    var descriptor = sourceRoot.resolve(MODULE_INFO);
    var sources = new ArrayList<Path>();
    sources.add(descriptor);
    try (var files = Files.walk(sourceRoot)) {
      files
        .filter(Files::isRegularFile)
        .filter(file -> file.toString().endsWith(JAVA_SUFFIX))
        .filter(file -> !file.equals(descriptor))
        .sorted()
        .forEach(sources::add);
    }
    return new WorkspaceModule(name, List.copyOf(sources));
  }

  private static String nameOf(Path dir) {
    var name = ObjectTools.illegalStateNull(dir.getFileName(), "no name on " + dir + ": not a workspace module");
    return name.toString();
  }

  private record WorkspaceModule(String name, List<Path> sources) {}
}
