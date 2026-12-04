// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.KalyxLock;
import com.xenoterracide.kalyx.lock.ModuleFacts;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.spi.ToolProvider;
import org.jspecify.annotations.Nullable;

/**
 * The test verb: patch-compiles each workspace module's whitebox suite into the built module,
 * then forks a fresh JVM to run it — the suite's untrusted code never runs in the engine's own
 * JVM.
 */
public final class TestCommand {

  private static final String LOCK_FILE = "kalyx.lock";

  private static final String SRC_DIR = "src";

  private static final String MAIN_SOURCES = "main/java";

  private static final String MODULE_INFO = "module-info.java";

  private static final String MODULE_INFO_CLASS = "module-info.class";

  private static final String JAVA_SUFFIX = ".java";

  private static final String OUT_DIR = "out";

  private static final String CLASSES_DIR = "classes";

  private static final String TEST_CLASSES_DIR = "test-classes";

  /** the module the fork opens the suite's test packages to, for JUnit's reflection. */
  private static final String OPENS_TARGET = "org.junit.platform.commons";

  private static final String JAVA_BIN = "java";

  private static final String MODULE_SEPARATOR = ",";

  private static final String VALUE_SEPARATOR = "=";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final String ADD_MODULES_OPTION = "--add-modules";

  /** how long a suite's fork may run before the parent kills it, absent a seam override. */
  private static final Duration DEFAULT_FORK_TIMEOUT = Duration.ofMinutes(10);

  private TestCommand() {}

  /**
   * Tests the project rooted at {@code args[1]}: the lock is verified against its pinned files,
   * each module's built descriptor is re-read, its suite is patch-compiled in-process, and a
   * forked JVM runs the suite's tests.
   *
   * @param args the verb's arguments: {@code args[1]} is the project root
   * @return the exit status: {@link ExitCode#OK} when every suite ran green, or
   *         {@link ExitCode#ERROR} after one printed line when the project cannot be tested
   */
  static int run(String[] args) {
    return run(args, DEFAULT_FORK_TIMEOUT);
  }

  /**
   * Tests the project rooted at {@code args[1]} under a bound on each suite fork: a fork that
   * does not exit within the bound is killed and fails the verb in one line, so untrusted suite
   * code can never wedge the parent. The bound is a seam the integration tests drive, not a CLI
   * flag.
   *
   * @param args the verb's arguments: {@code args[1]} is the project root
   * @param forkTimeout the bound on each suite fork's lifetime, must be positive
   * @return the exit status: {@link ExitCode#OK} when every suite ran green, or
   *         {@link ExitCode#ERROR} after one printed line when the project cannot be tested
   * @throws IllegalArgumentException when the bound is zero or negative
   */
  // catching any runtime failure is the CLI boundary's job: one printed line per error
  @SuppressWarnings("checkstyle:illegalcatch")
  static int run(String[] args, Duration forkTimeout) {
    Objects.requireNonNull(forkTimeout, "forkTimeout");
    if (forkTimeout.isZero() || forkTimeout.isNegative()) {
      throw new IllegalArgumentException("forkTimeout must be positive: " + forkTimeout);
    }
    try {
      var root = Path.of(args[1]).toAbsolutePath().normalize();
      var lock = ArtifactVerifier.readLock(root.resolve(LOCK_FILE));
      ArtifactVerifier.verify(lock);
      test(root, lock, forkTimeout);
      return ExitCode.OK.value();
    } catch (RuntimeException e) {
      return Errors.report(e);
    }
  }

  /**
   * Runs every workspace module's default suite.
   *
   * @param root the project root holding {@code src/<module>/{main,test}/java}
   * @param lock the project's verified lock
   * @param forkTimeout the bound on each suite fork's lifetime
   * @throws IllegalStateException when the workspace declares no modules or the resolve fails
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  private static void test(Path root, KalyxLock lock, Duration forkTimeout) {
    var argfile = lock.artifacts().isEmpty() ? null : BuildCommand.resolve(lock);
    try {
      var dirs = workspaceModules(root);
      for (var dir : dirs) {
        runSuite(root, lock, argfile, dir, siblingClasses(root, dirs, dir), forkTimeout);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not test the workspace of " + root, e);
    } finally {
      if (argfile != null) {
        delete(argfile);
      }
    }
  }

  /**
   * The module's compiled workspace siblings' output directories: the existing
   * {@code out/<dir>/classes} entries only, so a sibling the build never produced surfaces as
   * the launcher's own module-not-found.
   *
   * @param root the project root
   * @param dirs the workspace's module directory names
   * @param dir the suite's own module directory, excluded
   * @return the sibling output directories that exist
   */
  private static List<Path> siblingClasses(Path root, List<String> dirs, String dir) {
    return dirs
      .stream()
      .filter(other -> !other.equals(dir))
      .map(other -> root.resolve(OUT_DIR).resolve(other).resolve(CLASSES_DIR))
      .filter(Files::isDirectory)
      .toList();
  }

  /**
   * Runs one module's default suite: re-read the built descriptor, patch-compile the suite into
   * the module, fork the tool module against the patched module.
   *
   * @param root the project root
   * @param lock the project's verified lock
   * @param argfile jig's compile-time argfile, or null when the lock pins no artifacts
   * @param dir the module's source directory name under {@code src}
   * @param siblings the module's compiled workspace siblings' output directories
   * @param forkTimeout the bound on the suite fork's lifetime
   * @throws IOException when the suite's sources cannot be walked
   * @throws IllegalStateException when the module was never built, pins no framework, or its
   *         directory is not named after the module
   */
  private static void runSuite(
    Path root,
    KalyxLock lock,
    @Nullable Path argfile,
    String dir,
    List<Path> siblings,
    Duration forkTimeout
  ) throws IOException {
    var facts = facts(root, dir);
    requireModuleNameMatchesDirectory(facts, dir);
    var suite = Suite.defaultFor(facts, lock);
    var patchSet = root.resolve(suite.patchSet());
    var sources = testSources(patchSet);
    if (sources.isEmpty()) {
      // the module's suite is empty: nothing to patch, compile, or fork
      return;
    }
    if (argfile == null) {
      throw new IllegalStateException("the lock pins no artifacts: no test framework for " + dir + "'s suite");
    }
    var built = root.resolve(OUT_DIR).resolve(dir).resolve(CLASSES_DIR);
    var testClasses = root.resolve(OUT_DIR).resolve(dir).resolve(TEST_CLASSES_DIR);
    var run = new SuiteRun(facts.module(), built, testClasses, argfile, Closure.of(argfile), siblings);
    patchCompile(run, patchSet, sources, suite);
    fork(run, sources, suite, patchSet, forkTimeout);
  }

  private static void requireModuleNameMatchesDirectory(ModuleFacts facts, String dir) {
    if (!facts.module().equals(dir)) {
      throw new IllegalStateException(
        "src/" +
          dir +
          " declares module " +
          facts.module() +
          ": its suite lives at src/<module>/test/java, so the directory must be named after the module"
      );
    }
  }

  /**
   * Reads the module's descriptor facts from its built {@code module-info.class} — the built
   * artifact is the ground truth at test time.
   *
   * @param root the project root
   * @param dir the module's source directory name
   * @return the built module's name and requires
   * @throws IllegalStateException when the module has no built classes: the fix is to run
   *         {@code build}
   * @throws UncheckedIOException when the descriptor cannot be read
   */
  private static ModuleFacts facts(Path root, String dir) {
    var moduleInfo = root.resolve(OUT_DIR).resolve(dir).resolve(CLASSES_DIR).resolve(MODULE_INFO_CLASS);
    if (!Files.isRegularFile(moduleInfo)) {
      throw new IllegalStateException("no built classes at " + moduleInfo + ": run build before test");
    }
    try (var input = Files.newInputStream(moduleInfo)) {
      var descriptor = ModuleDescriptor.read(input);
      return new ModuleFacts(
        descriptor.name(),
        descriptor.requires().stream().map(ModuleDescriptor.Requires::name).sorted().toList()
      );
    } catch (IOException e) {
      throw new UncheckedIOException("could not read " + moduleInfo, e);
    }
  }

  /**
   * Lists the workspace's module directory names, the same set the build verb compiles.
   *
   * @param root the project root
   * @return the sorted module directory names under {@code src}
   * @throws IOException when {@code src} cannot be walked
   * @throws IllegalStateException when the workspace declares no modules
   */
  private static List<String> workspaceModules(Path root) throws IOException {
    var src = root.resolve(SRC_DIR);
    if (!Files.isDirectory(src)) {
      throw new IllegalStateException("no src directory at " + src + ": no workspace modules to test");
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
    return moduleDirs.stream().map(TestCommand::nameOf).toList();
  }

  private static String nameOf(Path dir) {
    var name = dir.getFileName();
    if (name == null) {
      throw new IllegalStateException("no name on " + dir + ": not a workspace module");
    }
    return name.toString();
  }

  /**
   * Lists a suite's test sources, sorted.
   *
   * @param patchSet the suite's test source root
   * @return the {@code .java} files under the patch set, empty when it does not exist
   * @throws IOException when the patch set cannot be walked
   */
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

  /**
   * Patch-compiles a suite into its module, in-process: the module is observable through its
   * built classes on the module path alongside its compiled siblings' outputs, the test sources
   * are listed as inputs, and the suite's reads widen what javac lets the patched sources see.
   *
   * @param run the suite's fork context
   * @param patchSet the suite's test source root
   * @param sources the suite's test sources
   * @param suite the suite being compiled
   * @throws IllegalStateException when the compile exits nonzero, with javac's output
   */
  private static void patchCompile(SuiteRun run, Path patchSet, List<Path> sources, Suite suite) {
    var args = new ArrayList<String>();
    args.add("@" + run.argfile());
    args.add(MODULE_PATH_OPTION);
    args.add(modulePath(run));
    args.add("--patch-module");
    args.add(run.module() + VALUE_SEPARATOR + patchSet);
    if (!suite.reads().isEmpty()) {
      // an empty reads list would emit a malformed --add-reads flag: javac rejects it
      args.add("--add-reads");
      args.add(run.module() + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, suite.reads()));
    }
    args.add("-d");
    args.add(run.testClasses().toString());
    sources.forEach(source -> args.add(source.toString()));
    runJavac(args);
  }

  /**
   * Forks {@code java} to run the suite: the tool module's launcher executes the patched module
   * with its compiled siblings observable on the module path, and a nonzero exit — a failed or
   * aborted suite — fails the verb carrying the fork's output.
   *
   * @param run the suite's fork context
   * @param sources the suite's test sources
   * @param suite the suite being run
   * @param patchSet the suite's test source root
   * @param forkTimeout the bound on the suite fork's lifetime
   * @throws IllegalStateException when the fork exits nonzero, with the launcher's output
   * @throws UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  private static void fork(SuiteRun run, List<Path> sources, Suite suite, Path patchSet, Duration forkTimeout) {
    var args = new ArrayList<String>();
    args.add("@" + run.argfile());
    args.add(MODULE_PATH_OPTION);
    args.add(modulePath(run));
    args.add(ADD_MODULES_OPTION);
    args.add(run.closure().addModules() + MODULE_SEPARATOR + run.module());
    args.add("--patch-module");
    args.add(run.module() + VALUE_SEPARATOR + run.testClasses());
    if (!suite.reads().isEmpty()) {
      // an empty reads list would emit a malformed --add-reads flag: the launcher rejects it
      args.add("--add-reads");
      args.add(run.module() + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, suite.reads()));
    }
    testPackages(sources, patchSet).forEach(pkg -> {
      args.add("--add-opens");
      args.add(run.module() + "/" + pkg + VALUE_SEPARATOR + OPENS_TARGET);
    });
    args.add("-m");
    args.add(suite.toolModule());
    args.add("execute");
    args.add("--select-module");
    args.add(run.module());
    runJava(args, run.module(), forkTimeout);
  }

  /**
   * The suite's full module path: the closure's jars, the module's built classes, and its
   * compiled siblings' outputs.
   *
   * @param run the suite's fork context
   * @return the module path the patch compile and the fork share
   */
  private static String modulePath(SuiteRun run) {
    var entries = new ArrayList<String>();
    entries.add(run.closure().modulePath());
    entries.add(run.built().toString());
    run.siblings().forEach(sibling -> entries.add(sibling.toString()));
    return String.join(File.pathSeparator, entries);
  }

  /**
   * The suite's test packages, the set the fork must open to JUnit's reflection.
   *
   * @param sources the suite's test sources
   * @param patchSet the suite's test source root
   * @return the distinct packages holding the sources, default-package sources excepted
   */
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

  private static void runJavac(List<String> args) {
    var javac = ToolProvider.findFirst("javac").orElseThrow(() ->
      new IllegalStateException("no javac ToolProvider on this JVM")
    );
    var out = new StringWriter();
    var err = new StringWriter();
    var code = javac.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
    if (code != 0) {
      throw new IllegalStateException("suite compile failed (exit " + code + "):\n" + out + err);
    }
  }

  /**
   * Forks the JVM binary through the bounded fork: the isolation contract — concurrent drain,
   * timed wait, kill on timeout — is {@link Fork}'s.
   *
   * @param args the launcher arguments after the binary
   * @param module the suite's module, naming the fork in every error
   * @param timeout the bound on the fork's lifetime
   * @throws IllegalStateException when the fork exits nonzero, with its output, or does not
   *         exit within the timeout, naming the suite and the timeout
   * @throws UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  private static void runJava(List<String> args, String module, Duration timeout) {
    var command = new ArrayList<String>(args.size() + 1);
    command.add(javaBinary().toString());
    command.addAll(args);
    Fork.run(command, module, timeout);
  }

  private static Path javaBinary() {
    var home = Objects.requireNonNull(System.getProperty("java.home"), "no java.home property");
    return Path.of(home).resolve("bin").resolve(JAVA_BIN);
  }

  private static void delete(Path file) {
    try {
      Files.delete(file);
    } catch (IOException e) {
      throw new UncheckedIOException("could not delete the argfile " + file, e);
    }
  }

  /**
   * One suite's fork context: the identities and paths the patch compile and the run share.
   *
   * @param module the module's JPMS name, the fork's flag identity
   * @param built the module's built production classes, a module-path entry
   * @param testClasses the suite's compiled classes, the runtime patch
   * @param argfile jig's compile-time argfile, restated by both commands
   * @param closure the argfile's module path and root modules, restated by the fork
   * @param siblings the compiled workspace siblings' output directories, module-path entries
   */
  private record SuiteRun(
    String module,
    Path built,
    Path testClasses,
    Path argfile,
    Closure closure,
    List<Path> siblings
  ) {}
}
