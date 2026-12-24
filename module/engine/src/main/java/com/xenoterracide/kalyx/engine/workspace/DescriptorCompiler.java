// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.io.File;
import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Compiles the workspace's module descriptors, stubbing requires observable nowhere. */
final class DescriptorCompiler {

  private static final Pattern MODULE_DECLARATION = Pattern.compile("\\b(?:open\\s+)?module\\s+([\\w.]+)");

  private static final Pattern REQUIRES_DIRECTIVE = Pattern.compile(
    "\\brequires\\s+(?:static\\s+|transitive\\s+)*([\\w.]+)\\s*;"
  );

  private static final Pattern NON_CODE = Pattern.compile(
    "//[^\n]*|(?s)/\\*.*?\\*/|\"\"\"(?s:(?:[^\\\\]|\\\\.)*?)\"\"\"|\"(?:[^\"\\\\\n]|\\\\.)*\""
  );

  private static final String MODULE_INFO = "module-info.java";

  private static final String OUTPUT_DIR = "out";

  private static final String OUTPUT_OPTION = "-d";

  private static final String STUB_SOURCES = "src";

  private static final Logger LOG = LogManager.getLogger(DescriptorCompiler.class);

  private DescriptorCompiler() {}

  static ModuleFacts scan(Path source) throws IOException {
    var text = stripCommentsAndLiterals(Files.readString(source));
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

  // literal contents are not declarations: an annotation value such as
  // @Deprecated(since = "module not.real") must never feed the scan
  private static String stripCommentsAndLiterals(String source) {
    var cleaned = new StringBuilder(source.length());
    var matcher = NON_CODE.matcher(source);
    while (matcher.find()) {
      matcher.appendReplacement(cleaned, " ");
    }
    matcher.appendTail(cleaned);
    return cleaned.toString();
  }

  static Set<String> unobservableRequires(List<WorkspaceModule> sources, List<Path> externalJars) {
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

  static List<Path> writeStubs(Set<String> missing, Path stubsRoot) throws IOException {
    if (missing.isEmpty()) {
      return List.of();
    }
    LOG.debug("stubbing the unobservable requires {}", missing);
    var sourceRoot = stubsRoot.resolve(STUB_SOURCES);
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

  static List<Path> externalModules(List<Path> externalJars, List<Path> stubs) {
    return Stream.concat(externalJars.stream(), stubs.stream()).toList();
  }

  static void compileDescriptors(List<WorkspaceModule> scanned, List<Path> externalModules, Path output) {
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
