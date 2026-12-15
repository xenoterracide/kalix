// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** A project's workspace modules, their descriptors, and their compiled output. */
public final class Workspace {

  private static final Pattern MODULE_DECLARATION = Pattern.compile("\\b(?:open\\s+)?module\\s+([\\w.]+)");

  private static final Pattern REQUIRES_DIRECTIVE = Pattern.compile(
    "\\brequires\\s+(?:static\\s+|transitive\\s+)*([\\w.]+)\\s*;"
  );

  private static final Pattern BLOCK_COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/");

  private static final Pattern LINE_COMMENTS = Pattern.compile("//[^\n]*");

  private static final String SRC_DIR = "src";

  private static final String MAIN_SOURCES = "main/java";

  private static final String MODULE_INFO = "module-info.java";

  private static final String MODULE_INFO_CLASS = "module-info.class";

  private static final String JAVA_SUFFIX = ".java";

  private static final String OUTPUT_DIR = "out";

  private static final String CLASSES_DIR = "classes";

  private static final String TEST_CLASSES_DIR = "test-classes";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final String OUTPUT_OPTION = "-d";

  private static final Logger LOG = LogManager.getLogger();

  private final Path root;

  /**
   * Binds the workspace to its normalized absolute project root.
   *
   * @param projectRoot the project root holding {@code src/<module>/main/java}
   */
  public Workspace(Path projectRoot) {
    this.root = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
  }

  /**
   * Returns the project root.
   *
   * @return the normalized absolute project root
   */
  public Path root() {
    return this.root;
  }

  /**
   * Reads every workspace descriptor, compiling them together against the external jars.
   *
   * <p>A module required but observable nowhere is represented by a synthesized empty stub. The
   * per-module source paths key each source root by its declared module, not its directory.</p>
   *
   * @param externalJars the external jars for the compile's module path
   * @param context the operation named when no workspace modules exist
   * @return one module per source directory, sorted by directory
   * @throws IllegalStateException when the workspace declares no modules, two directories
   *         declare the same module, or the compile fails
   * @throws UncheckedIOException when the descriptors cannot be read or written
   */
  public List<WorkspaceModule> read(List<Path> externalJars, String context) {
    Objects.requireNonNull(externalJars, "externalJars");
    Objects.requireNonNull(context, "context");
    try {
      var scanned = this.findAndScan(context);
      var workspace = Files.createTempDirectory("kalyx-descriptors-");
      try {
        var output = workspace.resolve(OUTPUT_DIR);
        Files.createDirectories(output);
        var stubs = DescriptorCompiler.writeStubs(
          DescriptorCompiler.unobservableRequires(scanned, externalJars),
          workspace.resolve("stubs")
        );
        DescriptorCompiler.compileDescriptors(scanned, DescriptorCompiler.externalModules(externalJars, stubs), output);
        return workspaceFacts(scanned, readFacts(output));
      } finally {
        deleteRecursively(workspace);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the descriptors of " + this.root, e);
    }
  }

  /**
   * Lists the workspace's module directory names without compiling their descriptors.
   *
   * @param context the operation named when no workspace modules exist
   * @return the sorted module directory names under {@code src}
   * @throws IOException when {@code src} cannot be walked
   * @throws IllegalStateException when the workspace declares no modules
   */
  public List<String> scanDirs(String context) throws IOException {
    Objects.requireNonNull(context, "context");
    var src = this.root.resolve(SRC_DIR);
    if (!Files.isDirectory(src)) {
      throw new IllegalStateException("no src directory at " + src + ": no workspace modules to " + context);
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
    return moduleDirs.stream().map(Workspace::nameOf).toList();
  }

  /**
   * Sorts workspace modules so every dependency precedes its dependents.
   *
   * @param modules the workspace modules
   * @return the modules in dependency order
   * @throws IllegalStateException naming a requires cycle's module chain
   */
  static List<WorkspaceModule> compileOrder(List<WorkspaceModule> modules) {
    var order = new DependencyOrder();
    modules.forEach(module -> order.byModule.put(module.facts().module(), module));
    modules.forEach(order::visit);
    return List.copyOf(order.ordered);
  }

  /**
   * Compiles every workspace module, dependencies before dependents.
   *
   * @param resolution the resolved closure whose arguments and module path the compile uses
   * @throws IllegalStateException when the workspace declares no modules, a requires cycle forms,
   *         or a compile fails
   * @throws UncheckedIOException when the workspace cannot be walked
   */
  public void compileAll(Resolution resolution) {
    Objects.requireNonNull(resolution, "resolution");
    try {
      var externalArgs = resolution.externalArgs();
      var sourcesByDir = new HashMap<String, List<Path>>();
      for (var dir : this.scanDirs("build")) {
        var sourceRoot = this.root.resolve(SRC_DIR).resolve(dir).resolve(MAIN_SOURCES);
        sourcesByDir.put(dir, readSources(sourceRoot));
      }
      var compiled = new ArrayList<Path>();
      for (var module : compileOrder(this.read(List.of(), "build"))) {
        var sources = Objects.requireNonNull(sourcesByDir.get(module.dir()), "no sources for src/" + module.dir());
        this.compileModule(externalArgs, module, sources, compiled, resolution);
        compiled.add(this.classesDir(module.dir()));
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not compile the workspace of " + this.root, e);
    }
  }

  /**
   * Returns a module's production output directory.
   *
   * @param dir the module's directory name
   * @return {@code root/out/<dir>/classes}
   */
  public Path classesDir(String dir) {
    return this.root.resolve(OUTPUT_DIR).resolve(dir).resolve(CLASSES_DIR);
  }

  /**
   * Returns a module's suite output directory.
   *
   * @param dir the module's directory name
   * @return {@code root/out/<dir>/test-classes}
   */
  public Path testClassesDir(String dir) {
    return this.root.resolve(OUTPUT_DIR).resolve(dir).resolve(TEST_CLASSES_DIR);
  }

  /**
   * Returns the other modules' existing production output directories.
   *
   * @param dirs the workspace's module directory names
   * @param dir the current module's directory, excluded
   * @return the compiled siblings' output directories
   */
  public List<Path> compiledSiblings(List<String> dirs, String dir) {
    return dirs
      .stream()
      .filter(other -> !other.equals(dir))
      .map(this::classesDir)
      .filter(Files::isDirectory)
      .toList();
  }

  /**
   * Reads a module's descriptor facts from its built output.
   *
   * @param dir the module's directory name
   * @return the built module's name and requires
   * @throws IllegalStateException when the module has no built classes
   * @throws UncheckedIOException when the descriptor cannot be read
   */
  public ModuleFacts builtFacts(String dir) {
    var moduleInfo = this.classesDir(dir).resolve(MODULE_INFO_CLASS);
    if (!Files.isRegularFile(moduleInfo)) {
      throw new IllegalStateException("no built classes at " + moduleInfo + ": run build before test");
    }
    return readFact(moduleInfo);
  }

  private List<WorkspaceModule> findAndScan(String context) throws IOException {
    var src = this.root.resolve(SRC_DIR);
    if (!Files.isDirectory(src)) {
      throw new IllegalStateException("no src directory at " + src + ": no workspace modules to " + context);
    }
    List<Path> dirs;
    try (var modules = Files.list(src)) {
      dirs = modules.toList();
    }
    var scanned = new ArrayList<WorkspaceModule>();
    var seen = new LinkedHashSet<String>();
    for (var dir : dirs) {
      scanDescriptor(dir, scanned, seen);
    }
    if (scanned.isEmpty()) {
      throw new IllegalStateException("no module-info.java under " + src.resolve("*/main/java"));
    }
    return scanned.stream().sorted(Comparator.comparing(WorkspaceModule::dir)).toList();
  }

  private static void scanDescriptor(Path dir, List<WorkspaceModule> scanned, Set<String> seen) throws IOException {
    var sourceRoot = dir.resolve(MAIN_SOURCES);
    var descriptor = sourceRoot.resolve(MODULE_INFO);
    if (!Files.isRegularFile(descriptor)) {
      return;
    }
    var facts = DescriptorCompiler.scan(descriptor);
    // two directories declaring one module would collide at the compile's module keys
    if (!seen.add(facts.module())) {
      throw new IllegalStateException("two source directories declare module " + facts.module());
    }
    scanned.add(new WorkspaceModule(nameOf(dir), sourceRoot, facts));
  }

  private static String nameOf(Path dir) {
    var name = dir.getFileName();
    return ObjectTools.illegalStateNull(name, "no name on " + dir + ": not a workspace module").toString();
  }

  private static List<WorkspaceModule> workspaceFacts(List<WorkspaceModule> scanned, List<ModuleFacts> facts) {
    var byModule = new HashMap<String, ModuleFacts>();
    facts.forEach(fact -> byModule.put(fact.module(), fact));
    return scanned
      .stream()
      .map(module ->
        new WorkspaceModule(
          module.dir(),
          module.sourceRoot(),
          Objects.requireNonNull(
            byModule.get(module.facts().module()),
            "no compiled descriptor for " + module.facts().module()
          )
        )
      )
      .toList();
  }

  private static List<ModuleFacts> readFacts(Path output) throws IOException {
    try (var modules = Files.list(output)) {
      return modules
        .filter(Files::isDirectory)
        .map(module -> module.resolve(MODULE_INFO_CLASS))
        .filter(Files::isRegularFile)
        .map(Workspace::readFact)
        .sorted(Comparator.comparing(ModuleFacts::module))
        .toList();
    }
  }

  private static ModuleFacts readFact(Path classFile) {
    try (var input = Files.newInputStream(classFile)) {
      var descriptor = ModuleDescriptor.read(input);
      return new ModuleFacts(
        descriptor.name(),
        descriptor.requires().stream().map(ModuleDescriptor.Requires::name).sorted().toList()
      );
    } catch (IOException e) {
      throw new UncheckedIOException("could not read " + classFile, e);
    }
  }

  private static List<Path> readSources(Path sourceRoot) throws IOException {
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
    return List.copyOf(sources);
  }

  private void compileModule(
    List<String> externalArgs,
    WorkspaceModule module,
    List<Path> sources,
    List<Path> siblings,
    Resolution resolution
  ) {
    var args = new ArrayList<String>(externalArgs);
    appendModulePath(args, resolution, siblings);
    args.add(OUTPUT_OPTION);
    args.add(this.classesDir(module.dir()).toString());
    sources.forEach(source -> args.add(source.toString()));
    Javac.locate().run(args, "build compile");
  }

  private static void appendModulePath(List<String> args, Resolution resolution, List<Path> siblings) {
    if (resolution.isEmpty() && siblings.isEmpty()) {
      return;
    }
    args.add(MODULE_PATH_OPTION);
    args.add(resolution.joinedModulePath(siblings));
  }

  private static void deleteRecursively(Path root) throws IOException {
    try (var files = Files.walk(root)) {
      files.sorted(Comparator.reverseOrder()).forEach(Workspace::delete);
    }
  }

  private static void delete(Path file) {
    try {
      Files.delete(file);
    } catch (IOException e) {
      throw new UncheckedIOException("could not delete " + file, e);
    }
  }

  private static final class DescriptorCompiler {

    private DescriptorCompiler() {}

    private static ModuleFacts scan(Path source) throws IOException {
      var text = stripComments(Files.readString(source));
      var declaration = MODULE_DECLARATION.matcher(text);
      if (!declaration.find()) {
        throw new IllegalStateException("no module declaration in " + source);
      }
      var requires = new LinkedHashSet<String>();
      var directive = REQUIRES_DIRECTIVE.matcher(text);
      while (directive.find()) {
        requires.add(directive.group(1));
      }
      return new ModuleFacts(declaration.group(1), List.copyOf(requires));
    }

    private static String stripComments(String source) {
      return LINE_COMMENTS.matcher(BLOCK_COMMENTS.matcher(source).replaceAll(" ")).replaceAll(" ");
    }

    private static Set<String> unobservableRequires(List<WorkspaceModule> sources, List<Path> externalJars) {
      var observable = new LinkedHashSet<String>();
      ModuleFinder.of(externalJars.toArray(Path[]::new))
        .findAll()
        .forEach(reference -> observable.add(reference.descriptor().name()));
      ModuleFinder.ofSystem()
        .findAll()
        .forEach(reference -> observable.add(reference.descriptor().name()));
      sources.forEach(module -> observable.add(module.facts().module()));
      var missing = new LinkedHashSet<String>();
      sources.forEach(module ->
        module
          .facts()
          .requires()
          .forEach(required -> {
            if (!observable.contains(required)) {
              missing.add(required);
            }
          })
      );
      return missing;
    }

    private static List<Path> writeStubs(Set<String> missing, Path stubsRoot) throws IOException {
      if (missing.isEmpty()) {
        return List.of();
      }
      LOG.debug("stubbing the unobservable requires {}", missing);
      var sourceRoot = stubsRoot.resolve(SRC_DIR);
      var sources = new ArrayList<Path>(missing.size());
      for (var module : missing) {
        var moduleRoot = sourceRoot.resolve(module);
        Files.createDirectories(moduleRoot);
        var source = moduleRoot.resolve(MODULE_INFO);
        Files.writeString(source, "module " + module + " {\n}\n");
        sources.add(source);
      }
      var args = new ArrayList<String>();
      args.add("--module-source-path");
      args.add(sourceRoot.resolve("*").toString());
      args.add(OUTPUT_OPTION);
      args.add(stubsRoot.resolve(OUTPUT_DIR).toString());
      sources.forEach(source -> args.add(source.toString()));
      Javac.locate().run(args, "descriptor compile");
      return List.of(stubsRoot.resolve(OUTPUT_DIR));
    }

    private static List<Path> externalModules(List<Path> externalJars, List<Path> stubs) {
      var entries = new ArrayList<Path>(externalJars);
      entries.addAll(stubs);
      return entries;
    }

    private static void compileDescriptors(List<WorkspaceModule> scanned, List<Path> externalModules, Path output) {
      var args = new ArrayList<String>();
      // the per-module form keys each descriptor's source root by the module it declares, so the
      // compile never validates a declaration against the workspace's own directory names
      scanned.forEach(module -> {
        args.add("--module-source-path");
        args.add(module.facts().module() + "=" + module.sourceRoot());
      });
      if (!externalModules.isEmpty()) {
        args.add("--module-path");
        args.add(String.join(File.pathSeparator, externalModules.stream().map(Path::toString).toList()));
      }
      args.add(OUTPUT_OPTION);
      args.add(output.toString());
      scanned.forEach(module -> args.add(module.descriptor().toString()));
      Javac.locate().run(args, "descriptor compile");
    }
  }

  private static final class DependencyOrder {

    private final Map<String, WorkspaceModule> byModule = new HashMap<>();

    private final List<WorkspaceModule> ordered = new ArrayList<>();

    private final Set<String> done = new HashSet<>();

    private final Set<String> chain = new LinkedHashSet<>();

    private void visit(WorkspaceModule module) {
      var name = module.facts().module();
      if (this.done.contains(name)) {
        return;
      }
      if (this.chain.contains(name)) {
        var cycle = String.join(" -> ", this.chain) + " -> " + name;
        throw new IllegalStateException("requires cycle in the workspace: " + cycle);
      }
      this.chain.add(name);
      module
        .facts()
        .requires()
        .forEach(required -> {
          var dependency = this.byModule.get(required);
          if (dependency != null) {
            this.visit(dependency);
          }
        });
      this.chain.remove(name);
      this.done.add(name);
      this.ordered.add(module);
    }
  }
}
