// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import com.xenoterracide.tools.java.util.ObjectTools;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.spi.ToolProvider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reads module descriptors: the workspace's by compiling them together, and a jar's directly
 * from its compiled {@code module-info.class}.
 */
public final class DescriptorTools {

  private static final Pattern MODULE_DECLARATION = Pattern.compile("\\b(?:open\\s+)?module\\s+([\\w.]+)");

  private static final Pattern REQUIRES_DIRECTIVE = Pattern.compile(
    "\\brequires\\s+(?:static\\s+|transitive\\s+)*([\\w.]+)\\s*;"
  );

  private static final Pattern BLOCK_COMMENTS = Pattern.compile("(?s)/\\*.*?\\*/");

  private static final Pattern LINE_COMMENTS = Pattern.compile("//[^\n]*");

  private static final String OUTPUT_DIR = "out";

  private static final Logger LOG = LogManager.getLogger();

  private DescriptorTools() {}

  /**
   * Reads the descriptors of every workspace module under the canonical source layout, sorted
   * by module name.
   *
   * <p>The {@code module-info.java} files are compiled together via the {@code javac} tool, with
   * the BOM jars as the external module path. A module that is required but observable nowhere
   * (not in the BOM jars, the workspace, or the system) is represented by a synthesized empty
   * stub, so the facts of what the descriptors require can be reported even when the BOM does
   * not cover it — the caller decides whether an uncovered {@code requires} is an error.</p>
   *
   * @param projectRoot the project root holding {@code src/<module>/main/java/module-info.java}
   * @param bomJars the BOM entry jars, used as the compile's external module path
   * @return one record per workspace module, sorted by module name
   * @throws IllegalStateException when the workspace declares no modules, two directories
   *         declare the same module, or the compile fails
   * @throws UncheckedIOException when the descriptors cannot be read or written
   */
  public static List<ModuleFacts> read(Path projectRoot, List<Path> bomJars) {
    return readWorkspace(projectRoot, bomJars)
      .stream()
      .map(WorkspaceDescriptor::facts)
      .sorted(Comparator.comparing(ModuleFacts::module))
      .toList();
  }

  /**
   * Reads the descriptors of every workspace module under the canonical source layout, keyed
   * by the directory each descriptor lives in.
   *
   * <p>Each descriptor is compiled with the shape {@link #read} uses: together via the
   * {@code javac} tool, the BOM jars as the external module path, and unobservable requires
   * stubbed. The compile's module source path maps each declared module to that module's own
   * source root, so the association comes from the declared module, never from assuming the
   * directory is named after it.</p>
   *
   * @param projectRoot the project root holding {@code src/<dir>/main/java/module-info.java}
   * @param bomJars the BOM entry jars, used as the compile's external module path
   * @return one record per workspace module, sorted by directory name, carrying the compiled
   *         descriptor's facts
   * @throws IllegalStateException when the workspace declares no modules, two directories
   *         declare the same module, or the compile fails
   * @throws UncheckedIOException when the descriptors cannot be read or written
   */
  public static List<WorkspaceDescriptor> readWorkspace(Path projectRoot, List<Path> bomJars) {
    Objects.requireNonNull(projectRoot, "projectRoot");
    Objects.requireNonNull(bomJars, "bomJars");
    try {
      var scanned = findAndScan(projectRoot);
      var workspace = Files.createTempDirectory("kalyx-descriptors-");
      try {
        var output = workspace.resolve(OUTPUT_DIR);
        Files.createDirectories(output);
        var stubs = writeStubs(unobservableRequires(scanned, bomJars), workspace.resolve("stubs"));
        compileDescriptors(scanned, externalModules(bomJars, stubs), output);
        return workspaceFacts(scanned, readFacts(output));
      } finally {
        deleteRecursively(workspace);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the descriptors of " + projectRoot, e);
    }
  }

  private static List<WorkspaceDescriptor> findAndScan(Path projectRoot) throws IOException {
    var src = projectRoot.resolve("src");
    if (!Files.isDirectory(src)) {
      throw new IllegalStateException("no src directory at " + src + ": no workspace modules to read");
    }
    List<Path> dirs;
    try (var modules = Files.list(src)) {
      dirs = modules.toList();
    }
    var scanned = new ArrayList<WorkspaceDescriptor>();
    var seen = new LinkedHashSet<String>();
    for (var dir : dirs) {
      scanDescriptor(dir, scanned, seen);
    }
    if (scanned.isEmpty()) {
      throw new IllegalStateException("no module-info.java under " + src.resolve("*/main/java"));
    }
    return scanned.stream().sorted(Comparator.comparing(WorkspaceDescriptor::dir)).toList();
  }

  private static void scanDescriptor(Path dir, List<WorkspaceDescriptor> scanned, Set<String> seen) throws IOException {
    var descriptor = dir.resolve("main/java/module-info.java");
    if (!Files.isRegularFile(descriptor)) {
      return;
    }
    var facts = scan(descriptor);
    // two directories declaring one module would collide at the compile's module keys
    if (!seen.add(facts.module())) {
      throw new IllegalStateException("two source directories declare module " + facts.module());
    }
    scanned.add(new WorkspaceDescriptor(nameOf(dir), descriptor, facts));
  }

  private static String nameOf(Path dir) {
    var name = dir.getFileName();
    return ObjectTools.illegalStateNull(name, "no name on " + dir + ": not a workspace module").toString();
  }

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

  private static Set<String> unobservableRequires(List<WorkspaceDescriptor> sources, List<Path> bomJars) {
    var observable = new LinkedHashSet<String>();
    ModuleFinder.of(bomJars.toArray(Path[]::new))
      .findAll()
      .forEach(reference -> observable.add(reference.descriptor().name()));
    ModuleFinder.ofSystem()
      .findAll()
      .forEach(reference -> observable.add(reference.descriptor().name()));
    sources.forEach(facts -> observable.add(facts.facts().module()));
    var missing = new LinkedHashSet<String>();
    sources.forEach(facts ->
      facts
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
    var sourceRoot = stubsRoot.resolve("src");
    var sources = new ArrayList<Path>(missing.size());
    for (var module : missing) {
      var moduleRoot = sourceRoot.resolve(module);
      Files.createDirectories(moduleRoot);
      var source = moduleRoot.resolve("module-info.java");
      Files.writeString(source, "module " + module + " {\n}\n");
      sources.add(source);
    }
    var args = new ArrayList<String>();
    args.add("--module-source-path");
    args.add(sourceRoot.resolve("*").toString());
    args.add("-d");
    args.add(stubsRoot.resolve(OUTPUT_DIR).toString());
    sources.forEach(source -> args.add(source.toString()));
    runJavac(args);
    return List.of(stubsRoot.resolve(OUTPUT_DIR));
  }

  private static List<Path> externalModules(List<Path> bomJars, List<Path> stubs) {
    var entries = new ArrayList<Path>(bomJars);
    entries.addAll(stubs);
    return entries;
  }

  private static void compileDescriptors(List<WorkspaceDescriptor> scanned, List<Path> externalModules, Path output) {
    var args = new ArrayList<String>();
    // the per-module form keys each descriptor's source root by the module it declares, so the
    // compile never validates a declaration against the workspace's own directory names
    scanned.forEach(descriptor -> {
      args.add("--module-source-path");
      args.add(
        descriptor.facts().module() + "=" + Objects.requireNonNull(descriptor.source().getParent(), "no source root")
      );
    });
    if (!externalModules.isEmpty()) {
      args.add("--module-path");
      args.add(String.join(File.pathSeparator, externalModules.stream().map(Path::toString).toList()));
    }
    args.add("-d");
    args.add(output.toString());
    scanned.forEach(descriptor -> args.add(descriptor.source().toString()));
    runJavac(args);
  }

  private static void runJavac(List<String> args) {
    var javac = ToolProvider.findFirst("javac").orElseThrow(() ->
      new IllegalStateException("no javac ToolProvider on this JVM")
    );
    var out = new StringWriter();
    var err = new StringWriter();
    var start = System.nanoTime();
    var code = javac.run(new PrintWriter(out), new PrintWriter(err), args.toArray(String[]::new));
    LOG.debug("javac {} in {}", (Object) args, Duration.ofNanos(System.nanoTime() - start));
    if (code != 0) {
      throw new IllegalStateException("descriptor compile failed (exit " + code + "):\n" + out + err);
    }
  }

  private static List<WorkspaceDescriptor> workspaceFacts(List<WorkspaceDescriptor> scanned, List<ModuleFacts> facts) {
    var byModule = new HashMap<String, ModuleFacts>();
    facts.forEach(fact -> byModule.put(fact.module(), fact));
    return scanned
      .stream()
      .map(descriptor ->
        new WorkspaceDescriptor(
          descriptor.dir(),
          descriptor.source(),
          Objects.requireNonNull(
            byModule.get(descriptor.facts().module()),
            "no compiled descriptor for " + descriptor.facts().module()
          )
        )
      )
      .toList();
  }

  private static List<ModuleFacts> readFacts(Path output) throws IOException {
    try (var modules = Files.list(output)) {
      return modules
        .filter(Files::isDirectory)
        .map(module -> module.resolve("module-info.class"))
        .filter(Files::isRegularFile)
        .map(DescriptorTools::readFact)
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

  private static void deleteRecursively(Path root) throws IOException {
    try (var files = Files.walk(root)) {
      files.sorted(Comparator.reverseOrder()).forEach(DescriptorTools::delete);
    }
  }

  private static void delete(Path file) {
    try {
      Files.delete(file);
    } catch (IOException e) {
      throw new UncheckedIOException("could not delete " + file, e);
    }
  }

  /**
   * Reads a jar's real module name from its {@code module-info.class}.
   *
   * @param jar the jar to read
   * @return the module name, or empty when the jar has no compiled module descriptor — an
   *         automatic-module jar, including a multi-release jar whose descriptor lives in a
   *         versioned directory
   * @throws UncheckedIOException when the jar cannot be opened or read
   */
  static Optional<String> jarModuleName(Path jar) {
    try (var jarFile = new JarFile(jar.toFile())) {
      return moduleDescriptorOf(jarFile).map(ModuleDescriptor::name);
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the module name of " + jar, e);
    }
  }

  private static Optional<ModuleDescriptor> moduleDescriptorOf(JarFile jarFile) throws IOException {
    var entry = jarFile.getJarEntry("module-info.class");
    if (entry == null) {
      return Optional.empty();
    }
    try (var input = jarFile.getInputStream(entry)) {
      return Optional.of(ModuleDescriptor.read(input));
    }
  }

  /**
   * One workspace module's source directory and the descriptor it declares.
   *
   * @param dir the module's directory name under {@code src}
   * @param source the descriptor the module's facts were read from
   * @param facts the module's descriptor facts
   */
  public record WorkspaceDescriptor(String dir, Path source, ModuleFacts facts) {}
}
