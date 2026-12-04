// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.DescriptorReader;
import com.xenoterracide.kalyx.lock.JigTool;
import com.xenoterracide.kalyx.lock.KalyxLock;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.spi.ToolProvider;
import org.jspecify.annotations.Nullable;

/**
 * The build verb: verifies the project's lock, resolves its closure, and compiles every module.
 */
public final class BuildCommand {

  private static final String LOCK_FILE = "kalyx.lock";

  private static final String SRC_DIR = "src";

  private static final String MAIN_SOURCES = "main/java";

  private static final String MODULE_INFO = "module-info.java";

  private static final String JAVA_SUFFIX = ".java";

  private static final String OUT_DIR = "out";

  private static final String CLASSES_DIR = "classes";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private BuildCommand() {}

  /**
   * Builds the project rooted at {@code args[1]}: the lock is verified against its pinned files,
   * jig resolves the closure's argfile, and each module's sources compile by direct listing into
   * {@code <root>/out/<module>/classes}.
   *
   * @param args the verb's arguments: {@code args[1]} is the project root
   * @return the exit status: {@link ExitCode#OK} when every module compiled, or
   *         {@link ExitCode#ERROR} after one printed line when the project cannot be built
   */
  // catching any runtime failure is the CLI boundary's job: one printed line per error
  @SuppressWarnings("checkstyle:illegalcatch")
  static int run(String[] args) {
    try {
      var root = Path.of(args[1]).toAbsolutePath().normalize();
      var lock = ArtifactVerifier.readLock(root.resolve(LOCK_FILE));
      ArtifactVerifier.verify(lock);
      build(root, lock);
      return ExitCode.OK.value();
    } catch (RuntimeException e) {
      return Errors.report(e);
    }
  }

  private static void build(Path root, KalyxLock lock) {
    if (lock.artifacts().isEmpty()) {
      compile(root, List.of(), null);
      return;
    }
    var argfile = resolve(lock);
    try {
      // the argfile carries the closure's --module-path and --add-modules, the spike's javac shape
      compile(root, List.of("@" + argfile), Closure.of(argfile));
    } finally {
      delete(argfile);
    }
  }

  /**
   * Resolves the lock's closure into the argfile jig writes — the seam the build and test verbs
   * share.
   *
   * @param lock the project's lock
   * @return the argfile jig wrote, carrying the closure's module path and root modules
   * @throws IllegalStateException when jig's resolve exits nonzero, with its output
   * @throws UncheckedIOException when the argfile cannot be created
   */
  static Path resolve(KalyxLock lock) {
    var args = new ArrayList<String>();
    for (var pin : lock.artifacts()) {
      args.add("--add-requires");
      args.add(pin.module() + "@" + pin.version());
    }
    args.addAll(List.of("--compile-time", "--resolve-options", "module-path,add-modules"));
    var jig = JigTool.locate();
    try {
      var argfile = Files.createTempFile("kalyx-build-", ".args");
      args.add("--write-argfile");
      args.add(argfile.toString());
      var out = new StringWriter();
      var err = new StringWriter();
      var code = jig.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
      if (code != 0) {
        // the argfile escapes only on success: the caller deletes what it receives
        delete(argfile);
        throw new IllegalStateException("jig resolve failed (exit " + code + "):\n" + out + err);
      }
      return argfile;
    } catch (IOException e) {
      throw new UncheckedIOException("could not resolve the lock's closure", e);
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
   * @param externalArgs the compile options before the sources: the closure's argfile, or
   *        nothing when the lock pins no artifacts
   * @param closure the argfile's module path, restated when siblings join it, or null when the
   *        lock pins no artifacts
   * @throws IllegalStateException when a workspace declares no modules, a requires cycle forms,
   *         or a compile fails
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  private static void compile(Path root, List<String> externalArgs, @Nullable Closure closure) {
    try {
      var byDir = new HashMap<String, WorkspaceModule>();
      workspaceModules(root).forEach(module -> byDir.put(module.name(), module));
      var compiled = new ArrayList<Path>();
      for (var dir : CompileOrder.dependencyDirs(DescriptorReader.readWorkspace(root, List.of()))) {
        var module = Objects.requireNonNull(byDir.get(dir), "no sources for src/" + dir);
        compileModule(root, externalArgs, module, compiled, closure);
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
    @Nullable Closure closure
  ) {
    var args = new ArrayList<String>(externalArgs);
    appendModulePath(args, closure, siblings);
    args.add("-d");
    args.add(root.resolve(OUT_DIR).resolve(module.name()).resolve(CLASSES_DIR).toString());
    module.sources().forEach(source -> args.add(source.toString()));
    runJavac(args);
  }

  /**
   * Appends the compile's module path: the closure's jars restated, then the already-compiled
   * siblings' output directories. The command line's value wins over the argfile's own, the
   * shape the test seam's patch compile proved.
   *
   * @param args the compile options being built
   * @param closure the argfile's module path, or null when the lock pins no artifacts
   * @param siblings the already-compiled siblings' output directories
   */
  private static void appendModulePath(List<String> args, @Nullable Closure closure, List<Path> siblings) {
    if (closure == null && siblings.isEmpty()) {
      return;
    }
    var entries = new ArrayList<String>();
    if (closure != null) {
      entries.add(closure.modulePath());
    }
    siblings.forEach(sibling -> entries.add(sibling.toString()));
    args.add(MODULE_PATH_OPTION);
    args.add(String.join(File.pathSeparator, entries));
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
    var name = dir.getFileName();
    if (name == null) {
      throw new IllegalStateException("no name on " + dir + ": not a workspace module");
    }
    return name.toString();
  }

  private static void runJavac(List<String> args) {
    var javac = ToolProvider.findFirst("javac").orElseThrow(() ->
      new IllegalStateException("no javac ToolProvider on this JVM")
    );
    var out = new StringWriter();
    var err = new StringWriter();
    var code = javac.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
    if (code != 0) {
      throw new IllegalStateException("build compile failed (exit " + code + "):\n" + out + err);
    }
  }

  private static void delete(Path file) {
    try {
      Files.delete(file);
    } catch (IOException e) {
      throw new UncheckedIOException("could not delete the argfile " + file, e);
    }
  }

  private record WorkspaceModule(String name, List<Path> sources) {}
}
