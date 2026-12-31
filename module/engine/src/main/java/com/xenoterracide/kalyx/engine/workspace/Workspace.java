// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import com.xenoterracide.kalyx.engine.internal.FileTools;
import com.xenoterracide.kalyx.engine.internal.StagedCompileOutput;
import com.xenoterracide.kalyx.engine.jig.Resolution;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** A project's workspace modules, their descriptors, and their compiled output. */
public final class Workspace {

  private static final String MODULE_SOURCES = "src/main/java";

  private static final String MODULE_INFO = "module-info.java";

  private static final String MODULE_INFO_CLASS = "module-info.class";

  private static final String JAVA_SUFFIX = ".java";

  private static final String OUTPUT_DIR = "out";

  private static final String CLASSES_DIR = "classes";

  private static final String MODULE_PATH_OPTION = "--module-path";

  private static final String OUTPUT_OPTION = "-d";

  private final Logger log = LogManager.getLogger(this.getClass());

  private final Path root;

  private final Subprojects subprojects;

  private final CleanupOperations cleanupOperations;

  /**
   * Binds the workspace to its normalized absolute project root, discovering subprojects by
   * convention.
   *
   * @param projectRoot the project root holding conventional {@code <dir>/src/main/java}
   *         subprojects, flat at the root or one container level deep
   */
  public Workspace(Path projectRoot) {
    this(projectRoot, List.of(), FileTools::deleteRecursively);
  }

  /**
   * Binds the workspace to declared subprojects.
   *
   * @param projectRoot the project root
   * @param subprojects root-relative subproject directories; an empty list discovers by convention
   */
  public Workspace(Path projectRoot, List<String> subprojects) {
    this(projectRoot, subprojects, FileTools::deleteRecursively);
  }

  Workspace(Path projectRoot, List<String> subprojects, CleanupOperations cleanupOperations) {
    this.root = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
    this.subprojects = new Subprojects(this.root, Objects.requireNonNull(subprojects, "subprojects"));
    this.cleanupOperations = cleanupOperations;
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
    Objects.requireNonNull(externalJars, "bomJars");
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
        this.deleteWorkspace(workspace);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the descriptors of " + this.root, e);
    }
  }

  /**
   * Lists the workspace's subprojects without compiling their descriptors.
   *
   * @param context the operation named when no workspace modules exist
   * @return the sorted root-relative subproject paths
   * @throws IOException when the project root cannot be walked
   * @throws IllegalStateException when the workspace holds no modules, a declared subproject is
   *         not root-relative, or a declared subproject lacks sources
   */
  public List<String> scanDirs(String context) throws IOException {
    Objects.requireNonNull(context, "context");
    return this.subprojects.dirs(context).stream().map(this::keyOf).toList();
  }

  /**
   * Sorts workspace modules so every dependency precedes its dependents.
   *
   * @param modules the workspace modules
   * @return the modules in dependency order
   * @throws IllegalStateException naming a requires cycle's module chain
   */
  static List<WorkspaceModule> compileOrder(List<WorkspaceModule> modules) {
    return DependencyOrder.sort(modules);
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
      var sourcesByDir = new HashMap<String, List<Path>>();
      for (var dir : this.subprojects.dirs("build")) {
        sourcesByDir.put(this.keyOf(dir), readSources(dir.resolve(MODULE_SOURCES)));
      }
      var compiled = new ArrayList<Path>();
      // the ordering compile needs the closure's jars: a descriptor that imports
      // from a required module cannot compile against a stub
      for (var module : compileOrder(this.read(resolution.modulePath(), "build"))) {
        var sources = Objects.requireNonNull(sourcesByDir.get(module.dir()), "no sources for " + module.dir());
        this.compileModule(new ModuleSources(module, sources), compiled, resolution);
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

  private List<WorkspaceModule> findAndScan(String context) throws IOException {
    var scanned = new ArrayList<WorkspaceModule>();
    var seen = new LinkedHashSet<String>();
    for (var dir : this.subprojects.dirs(context)) {
      scanDescriptor(dir, scanned, seen);
    }
    return scanned.stream().sorted(Comparator.comparing(WorkspaceModule::dir)).toList();
  }

  private void scanDescriptor(Path dir, List<WorkspaceModule> scanned, Set<String> seen) throws IOException {
    var sourceRoot = dir.resolve(MODULE_SOURCES);
    var descriptor = sourceRoot.resolve(MODULE_INFO);
    if (!Files.isRegularFile(descriptor)) {
      return;
    }
    var facts = DescriptorScanner.scan(descriptor);
    // two directories declaring one module would collide at the compile's module keys
    if (!seen.add(facts.module())) {
      throw new IllegalStateException("two source directories declare module " + facts.module());
    }
    scanned.add(new WorkspaceModule(this.keyOf(dir), sourceRoot, facts));
  }

  private String keyOf(Path dir) {
    return this.root.relativize(dir).toString();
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
    ModuleSources moduleSources,
    List<Path> siblings,
    Resolution resolution
  ) throws IOException {
    var module = moduleSources.module();
    var output = this.classesDir(module.dir());
    try (var staged = StagedCompileOutput.beside(output)) {
      var args = new ArrayList<String>(resolution.externalArgs());
      appendModulePath(args, resolution, siblings);
      args.add(OUTPUT_OPTION);
      args.add(staged.directory().toString());
      moduleSources.sources().forEach(source -> args.add(source.toString()));
      Javac.locate().run(args, "build compile");
      staged.commit();
    }
  }

  private static void appendModulePath(List<String> args, Resolution resolution, List<Path> siblings) {
    if (resolution.modulePath().isEmpty() && siblings.isEmpty()) {
      return;
    }
    args.add(MODULE_PATH_OPTION);
    args.add(resolution.joinedModulePath(siblings));
  }

  private void deleteWorkspace(Path workspace) {
    try {
      this.cleanupOperations.deleteRecursively(workspace);
    } catch (IOException | UncheckedIOException e) {
      this.log.warn("could not delete the descriptor workspace {}", workspace, e);
    }
  }
}
