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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
  // catching any runtime failure is the CLI boundary's job: one printed line per error
  @SuppressWarnings("checkstyle:illegalcatch")
  static int run(String[] args) {
    try {
      var root = Path.of(args[1]).toAbsolutePath().normalize();
      var lock = ArtifactVerifier.readLock(root.resolve(LOCK_FILE));
      ArtifactVerifier.verify(lock);
      test(root, lock);
      return ExitCode.OK.value();
    } catch (RuntimeException e) {
      System.err.println("kalyx: " + e.getMessage());
      return ExitCode.ERROR.value();
    }
  }

  /**
   * Runs every workspace module's default suite.
   *
   * @param root the project root holding {@code src/<module>/{main,test}/java}
   * @param lock the project's verified lock
   * @throws IllegalStateException when the workspace declares no modules or the resolve fails
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  private static void test(Path root, KalyxLock lock) {
    var argfile = lock.artifacts().isEmpty() ? null : BuildCommand.resolve(lock);
    try {
      for (var dir : workspaceModules(root)) {
        runSuite(root, lock, argfile, dir);
      }
      if (argfile != null) {
        delete(argfile);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not test the workspace of " + root, e);
    }
  }

  /**
   * Runs one module's default suite: re-read the built descriptor, patch-compile the suite into
   * the module, fork the tool module against the patched module.
   *
   * @param root the project root
   * @param lock the project's verified lock
   * @param argfile jig's compile-time argfile, or null when the lock pins no artifacts
   * @param dir the module's source directory name under {@code src}
   * @throws IOException when the suite's sources cannot be walked
   * @throws IllegalStateException when the module was never built or pins no framework
   */
  private static void runSuite(Path root, KalyxLock lock, @Nullable Path argfile, String dir) throws IOException {
    var facts = facts(root, dir);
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
    var run = new SuiteRun(facts.module(), built, testClasses, argfile, closure(argfile));
    patchCompile(run, patchSet, sources, suite);
    fork(run, sources, suite, patchSet);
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
   * built classes on the module path, the test sources are listed as inputs, and the suite's
   * reads widen what javac lets the patched sources see.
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
    args.add(run.closure().modulePath() + File.pathSeparator + run.built());
    args.add("--patch-module");
    args.add(run.module() + VALUE_SEPARATOR + patchSet);
    args.add("--add-reads");
    args.add(run.module() + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, suite.reads()));
    args.add("-d");
    args.add(run.testClasses().toString());
    sources.forEach(source -> args.add(source.toString()));
    runJavac(args);
  }

  /**
   * Forks {@code java} to run the suite: the tool module's launcher executes the patched module,
   * and a nonzero exit — a failed or aborted suite — fails the verb carrying the fork's output.
   *
   * @param run the suite's fork context
   * @param sources the suite's test sources
   * @param suite the suite being run
   * @param patchSet the suite's test source root
   * @throws IllegalStateException when the fork exits nonzero, with the launcher's output
   * @throws UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  private static void fork(SuiteRun run, List<Path> sources, Suite suite, Path patchSet) {
    var args = new ArrayList<String>();
    args.add("@" + run.argfile());
    args.add(MODULE_PATH_OPTION);
    args.add(run.closure().modulePath() + File.pathSeparator + run.built());
    args.add(ADD_MODULES_OPTION);
    args.add(run.closure().addModules() + MODULE_SEPARATOR + run.module());
    args.add("--patch-module");
    args.add(run.module() + VALUE_SEPARATOR + run.testClasses());
    args.add("--add-reads");
    args.add(run.module() + VALUE_SEPARATOR + String.join(MODULE_SEPARATOR, suite.reads()));
    testPackages(sources, patchSet).forEach(pkg -> {
      args.add("--add-opens");
      args.add(run.module() + "/" + pkg + VALUE_SEPARATOR + OPENS_TARGET);
    });
    args.add("-m");
    args.add(suite.toolModule());
    args.add("execute");
    args.add("--select-module");
    args.add(run.module());
    runJava(args);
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
   * Forks the JVM binary and waits for its exit.
   *
   * @param args the launcher arguments after the binary
   * @throws IllegalStateException when the forked suite exits nonzero, with its output
   * @throws UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  private static void runJava(List<String> args) {
    var binary = javaBinary();
    var command = new ArrayList<String>(args.size() + 1);
    command.add(binary.toString());
    command.addAll(args);
    try {
      var process = new ProcessBuilder(command).redirectErrorStream(true).start();
      var output = output(process);
      var exit = process.onExit().join().exitValue();
      if (exit != 0) {
        throw new IllegalStateException("suite run failed (exit " + exit + "):\n" + output);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not fork " + binary, e);
    }
  }

  private static String output(Process process) {
    try (var input = process.getInputStream()) {
      return new String(input.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the suite fork's output", e);
    }
  }

  /**
   * Restates the argfile's two values: the closure's module path and the resolve's root modules.
   *
   * @param argfile the argfile jig wrote
   * @return the argfile's raw {@code --module-path} and {@code --add-modules} values
   * @throws IllegalStateException when the argfile lacks an option or its value
   * @throws UncheckedIOException when the argfile cannot be read
   */
  private static Closure closure(Path argfile) {
    try {
      var lines = Files.readAllLines(argfile);
      return new Closure(value(lines, MODULE_PATH_OPTION, argfile), value(lines, ADD_MODULES_OPTION, argfile));
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the argfile " + argfile, e);
    }
  }

  private static String value(List<String> lines, String option, Path file) {
    var index = lines.indexOf(option);
    if (index < 0 || index + 1 >= lines.size()) {
      throw new IllegalStateException("argfile " + file + " lacks " + option + " or its value");
    }
    return lines.get(index + 1);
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
   */
  private record SuiteRun(String module, Path built, Path testClasses, Path argfile, Closure closure) {}

  /**
   * The argfile's two restated values, exactly as jig wrote them.
   *
   * @param modulePath the closure's module path
   * @param addModules the resolve's root modules
   */
  private record Closure(String modulePath, String addModules) {}
}
