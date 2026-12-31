// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.engine.jig.Resolution;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkspaceTest {

  @TempDir
  private Path tempDir;

  @Test
  void readReturnsFactsExcludingJavaBase() throws Exception {
    var root = this.writeModule("com.example.app", "java.logging");

    var facts = readFacts(root, List.of());

    assertThat(facts)
      .singleElement()
      .satisfies(module -> {
        assertThat(module.module()).isEqualTo("com.example.app");
        assertThat(module.requires()).containsExactly("java.logging");
      });
  }

  @Test
  void readExtractsRequiresOfModulesMissingFromTheBomJars() throws Exception {
    var root = this.writeModule("com.example.app", "some.unresolved.module", "another.missing.one");

    var facts = readFacts(root, List.of());

    assertThat(facts)
      .singleElement()
      .satisfies(module -> {
        assertThat(module.requires()).containsExactlyInAnyOrder("some.unresolved.module", "another.missing.one");
      });
  }

  @Test
  void readResolvesRequiresAgainstTheBomJars() throws Exception {
    var dep = this.compileFakeBomDep("fake.bom.dep");
    var root = this.writeModule("com.example.app", "fake.bom.dep");

    var facts = readFacts(root, List.of(dep));

    assertThat(facts)
      .singleElement()
      .satisfies(module -> {
        assertThat(module.requires()).containsExactly("fake.bom.dep");
      });
  }

  @Test
  void readCompilesSiblingWorkspaceModulesTogether() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    writeModuleTo(root, "com.example.util", "com.example.app");

    var facts = readFacts(root, List.of());

    assertThat(facts).extracting(ModuleFacts::module).containsExactly("com.example.app", "com.example.util");
    assertThat(facts)
      .filteredOn(module -> module.module().equals("com.example.util"))
      .singleElement()
      .satisfies(module -> assertThat(module.requires()).containsExactly("com.example.app"));
  }

  @Test
  void readWorkspaceKeysFactsBySourceDirectory() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    writeModuleTo(root, "com.example.util", "com.example.app");

    var descriptors = new Workspace(root).read(List.of(), "read");

    assertThat(descriptors).extracting(WorkspaceModule::dir).containsExactly("com.example.app", "com.example.util");
    assertThat(descriptors)
      .filteredOn(descriptor -> descriptor.dir().equals("com.example.util"))
      .singleElement()
      .satisfies(descriptor -> {
        assertThat(descriptor.facts().module()).isEqualTo("com.example.util");
        assertThat(descriptor.facts().requires()).containsExactly("com.example.app");
      });
  }

  @Test
  void readIgnoresDeclarationsInsideStringLiterals() throws Exception {
    var root = this.tempDir;
    var source = root.resolve("com.example.app/src/main/java");
    Files.createDirectories(source);
    Files.writeString(
      source.resolve("module-info.java"),
      """
      @Deprecated(since = "module not.real; requires evil;")
      module com.example.app {
      }
      """
    );

    var facts = readFacts(root, List.of());

    assertThat(facts)
      .singleElement()
      .satisfies(module -> {
        assertThat(module.module()).isEqualTo("com.example.app");
        assertThat(module.requires()).isEmpty();
      });
  }

  @Test
  void readWorkspaceAssociatesTheDeclaredModuleNotTheDirName() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    var renamed = root.resolve("renamed/src/main/java");
    Files.createDirectories(renamed);
    Files.writeString(
      renamed.resolve("module-info.java"),
      "module com.example.util {\n  requires com.example.app;\n}\n"
    );

    var descriptors = new Workspace(root).read(List.of(), "read");

    assertThat(descriptors).extracting(WorkspaceModule::dir).containsExactly("com.example.app", "renamed");
    assertThat(descriptors)
      .filteredOn(descriptor -> descriptor.dir().equals("renamed"))
      .singleElement()
      .satisfies(descriptor -> {
        assertThat(descriptor.facts().module()).isEqualTo("com.example.util");
        assertThat(descriptor.facts().requires()).containsExactly("com.example.app");
      });
  }

  @Test
  void readWorkspaceFailsWhenTwoDirectoriesDeclareTheSameModule() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    var twin = root.resolve("com.example.twin/src/main/java");
    Files.createDirectories(twin);
    Files.writeString(twin.resolve("module-info.java"), "module com.example.app {\n}\n");

    assertThatThrownBy(() -> new Workspace(root).read(List.of(), "read"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("two source directories declare module com.example.app");
  }

  @Test
  void readRejectsNullBomJars() {
    var root = this.tempDir;

    assertThatThrownBy(() -> new Workspace(root).read(null, "read"))
      .isInstanceOf(NullPointerException.class)
      .hasMessage("bomJars");
  }

  @Test
  void readFailsWhenNoDescriptorsExist() {
    assertThatThrownBy(() -> readFacts(this.tempDir, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module-info.java under")
      .hasMessageContaining(": no workspace modules to read");
  }

  @Test
  void readFailsWithDiagnosticsOnABrokenDescriptor() throws Exception {
    var root = this.writeModule("com.example.app", ";; broken");

    assertThatThrownBy(() -> readFacts(root, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("error");
  }

  @Test
  void readFailsWhenTheWorkspaceHoldsNoDescriptors() throws Exception {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("com.example.app/src/main/java"));

    assertThatThrownBy(() -> readFacts(root, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module-info.java under")
      .hasMessageContaining(": no workspace modules to read");
  }

  @Test
  void readFailsWhenADeclarationIsMissingFromTheSource() throws Exception {
    var source = this.tempDir.resolve("com.example.app/src/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), "// no declaration\n");

    assertThatThrownBy(() -> readFacts(this.tempDir, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module declaration");
  }

  @Test
  void compileAllCompilesSourcesInDependencyOrder() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.dep", "com.example.provider");
    writeModuleTo(root, "com.example.provider");
    Files.writeString(
      root.resolve("com.example.provider/src/main/java/module-info.java"),
      "module com.example.provider {\n  exports com.example.provider;\n}\n"
    );
    var provider = root.resolve("com.example.provider/src/main/java/com/example/provider");
    Files.createDirectories(provider);
    Files.writeString(
      provider.resolve("Text.java"),
      """
      package com.example.provider;

      public final class Text {
        private Text() {}

        public static String get() {
          return "ok";
        }
      }
      """
    );
    var dependent = root.resolve("com.example.dep/src/main/java/com/example/dep");
    Files.createDirectories(dependent);
    Files.writeString(
      dependent.resolve("Greeter.java"),
      """
      package com.example.dep;

      import com.example.provider.Text;

      public final class Greeter {
        private Greeter() {}

        public static String greet() {
          return Text.get();
        }
      }
      """
    );
    var workspace = new Workspace(root);

    workspace.compileAll(Resolution.empty());

    assertThat(root.resolve("out/com.example.provider/classes/com/example/provider/Text.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.dep/classes/com/example/dep/Greeter.class")).isRegularFile();
  }

  @Test
  void compileAllCompilesADescriptorThatImportsFromAResolvedModule() throws Exception {
    var dep = this.compileFakeAnnotatedDep();
    var source = this.tempDir.resolve("com.example.app/src/main/java");
    Files.createDirectories(source);
    Files.writeString(
      source.resolve("module-info.java"),
      """
      import com.example.annotations.Marker;

      @Marker
      module com.example.app {
        requires fake.bom.dep;
      }
      """
    );

    new Workspace(this.tempDir).compileAll(new Resolution(List.of(dep), List.of("fake.bom.dep"), null));

    assertThat(this.tempDir.resolve("out/com.example.app/classes/module-info.class")).isRegularFile();
  }

  @Test
  void compileAllRemovesClassesOfDeletedSources() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app");
    var source = root.resolve("com.example.app/src/main/java/com/example/app");
    Files.createDirectories(source);
    var survivor = source.resolve("Survivor.java");
    var deleted = source.resolve("Deleted.java");
    Files.writeString(
      survivor,
      """
      package com.example.app;

      public final class Survivor {}
      """
    );
    Files.writeString(
      deleted,
      """
      package com.example.app;

      public final class Deleted {}
      """
    );
    var workspace = new Workspace(root);
    var classes = workspace.classesDir("com.example.app").resolve("com/example/app");
    var survivorClass = classes.resolve("Survivor.class");
    var deletedClass = classes.resolve("Deleted.class");

    workspace.compileAll(Resolution.empty());

    assertThat(survivorClass).isRegularFile();
    assertThat(deletedClass).isRegularFile();

    Files.delete(deleted);
    workspace.compileAll(Resolution.empty());

    assertThat(survivorClass).isRegularFile();
    assertThat(deletedClass).doesNotExist();
  }

  @Test
  void compileAllKeepsLastGoodClassesWhenCompilationFails() throws IOException {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app");
    var source = root.resolve("com.example.app/src/main/java/com/example/app");
    Files.createDirectories(source);
    var changedSource = source.resolve("Changed.java");
    Files.writeString(
      changedSource,
      """
      package com.example.app;

      public final class Changed {
        public static String value() {
          return "before";
        }
      }
      """
    );
    Files.writeString(
      source.resolve("Untouched.java"),
      """
      package com.example.app;

      public final class Untouched {}
      """
    );
    var workspace = new Workspace(root);
    var classes = workspace.classesDir("com.example.app");
    workspace.compileAll(Resolution.empty());
    var before = readClassBytes(classes);
    assertThat(before.keySet()).containsExactlyInAnyOrder(
      Path.of("module-info.class"),
      Path.of("com/example/app/Changed.class"),
      Path.of("com/example/app/Untouched.class")
    );
    Files.writeString(
      changedSource,
      """
      package com.example.app;

      public final class Changed {
        public static String value() {
          return "after";
        }
      }

      final class Partial {}
      """
    );
    Files.writeString(
      source.resolve("Broken.java"),
      """
      package com.example.app;

      public final class Broken {
        void broken() {
          doesNotExist();
        }
      }
      """
    );

    assertThatThrownBy(() -> workspace.compileAll(Resolution.empty()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageStartingWith("build compile failed (exit ")
      .hasMessageContaining("Broken.java");

    assertClassBytesUnchanged(classes, before);
    assertThat(classes.resolve("com/example/app/Partial.class")).doesNotExist();
    assertOnlyOutputRemains(classes);
  }

  @Test
  void scanDirsSortsSubprojectsAndFiltersOtherEntries() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "z");
    writeModuleTo(root, "a");
    Files.createDirectories(root.resolve("empty"));
    Files.writeString(root.resolve("plain"), "not a module\n");

    assertThat(new Workspace(root).scanDirs("test")).containsExactly("a", "z");
  }

  @Test
  void scanDirsFailsNamingTheContextWhenNoSubprojectsExist() {
    assertThatThrownBy(() -> new Workspace(this.tempDir).scanDirs("test"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module-info.java under")
      .hasMessageContaining(": no workspace modules to test");
  }

  @Test
  void scanDirsSkipsDirectoriesWithoutDescriptors() throws Exception {
    Files.createDirectories(this.tempDir.resolve("empty"));

    assertThatThrownBy(() -> new Workspace(this.tempDir).scanDirs("test"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module-info.java under")
      .hasMessageContaining(": no workspace modules to test");
  }

  @Test
  void compileAllFailsNamingTheContextWhenNoSubprojectsExist() {
    assertThatThrownBy(() -> new Workspace(this.tempDir).compileAll(Resolution.empty()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module-info.java under")
      .hasMessageContaining(": no workspace modules to build");
  }

  @Test
  void readDiscoversSubprojectsInsideAContainerDirectory() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root.resolve("modules"), "com.example.nested", "java.logging");

    var facts = readFacts(root, List.of());

    assertThat(facts)
      .singleElement()
      .satisfies(module -> assertThat(module.module()).isEqualTo("com.example.nested"));
  }

  @Test
  void readKeysNestedSubprojectsByTheirRootRelativePath() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root.resolve("modules"), "com.example.nested", "java.logging");

    var descriptors = new Workspace(root).read(List.of(), "read");

    assertThat(descriptors)
      .singleElement()
      .satisfies(descriptor -> {
        assertThat(descriptor.dir()).isEqualTo("modules/com.example.nested");
        assertThat(descriptor.sourceRoot()).isEqualTo(root.resolve("modules/com.example.nested/src/main/java"));
      });
  }

  @Test
  void readTreatsADirectoryWithItsOwnSourcesAsASubprojectNotAContainer() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "both", "java.logging");
    writeModuleTo(root.resolve("both"), "com.example.child", "java.logging");

    var descriptors = new Workspace(root).read(List.of(), "read");

    assertThat(descriptors).extracting(WorkspaceModule::dir).containsExactly("both");
  }

  @Test
  void compileAllWritesNestedOutputUnderTheRelativePath() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root.resolve("modules"), "com.example.nested");

    new Workspace(root).compileAll(Resolution.empty());

    assertThat(root.resolve("out/modules/com.example.nested/classes/module-info.class")).isRegularFile();
  }

  @Test
  void readUsesTheDeclaredSubprojectsOnly() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    writeModuleTo(root, "com.example.util", "com.example.app");

    var descriptors = new Workspace(root, List.of("com.example.app")).read(List.of(), "read");

    assertThat(descriptors).extracting(WorkspaceModule::dir).containsExactly("com.example.app");
  }

  @Test
  void readFailsWhenADeclaredSubprojectHasNoSources() {
    assertThatThrownBy(() -> new Workspace(this.tempDir, List.of("modules/absent")).read(List.of(), "read"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("declared subproject modules/absent has no module-info.java under src/main/java");
  }

  @Test
  void scanDirsRejectsADeclaredSubprojectOutsideTheRoot(@TempDir Path outside) throws IOException {
    writeModuleTo(outside, "com.example.outside", "java.logging");
    var entry = this.tempDir.relativize(outside.resolve("com.example.outside")).toString();

    assertThatThrownBy(() -> new Workspace(this.tempDir, List.of(entry)).scanDirs("scan"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("declared subproject " + entry + " is not root-relative");
  }

  @Test
  void scanDirsRejectsAnAbsoluteDeclaredSubproject(@TempDir Path outside) throws IOException {
    writeModuleTo(outside, "com.example.outside", "java.logging");
    var entry = outside.resolve("com.example.outside").toString();

    assertThatThrownBy(() -> new Workspace(this.tempDir, List.of(entry)).scanDirs("scan"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("declared subproject " + entry + " is not root-relative");
  }

  @Test
  void scanDirsRejectsAnAbsoluteDeclaredSubprojectInsideTheRoot() throws IOException {
    writeModuleTo(this.tempDir, "com.example.app", "java.logging");
    var entry = this.tempDir.resolve("com.example.app").toString();

    assertThatThrownBy(() -> new Workspace(this.tempDir, List.of(entry)).scanDirs("scan"))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("declared subproject " + entry + " is not root-relative");
  }

  @Test
  void pathsUseTheNormalizedProjectRoot() {
    var root = this.tempDir.resolve("project");
    var workspace = new Workspace(this.tempDir.resolve("project/../project"));
    var sourceRoot = Path.of("m/src/main/java");
    var module = new WorkspaceModule("m", sourceRoot, new ModuleFacts("m", List.of()));

    assertThat(workspace.root()).isEqualTo(root);
    assertThat(workspace.classesDir("m")).isEqualTo(root.resolve("out/m/classes"));
    assertThat(module.descriptor()).isEqualTo(sourceRoot.resolve("module-info.java"));
  }

  private static Map<Path, byte[]> readClassBytes(Path output) throws IOException {
    var bytes = new HashMap<Path, byte[]>();
    try (var files = Files.walk(output)) {
      for (var file : files.filter(Files::isRegularFile).toList()) {
        bytes.put(output.relativize(file), Files.readAllBytes(file));
      }
    }
    return bytes;
  }

  private static void assertClassBytesUnchanged(Path output, Map<Path, byte[]> before) throws IOException {
    var after = readClassBytes(output);
    assertThat(after.keySet()).isEqualTo(before.keySet());
    for (var entry : before.entrySet()) {
      assertThat(after.get(entry.getKey())).as("class bytes for %s", entry.getKey()).isEqualTo(entry.getValue());
    }
  }

  private static void assertOnlyOutputRemains(Path output) throws IOException {
    try (var files = Files.list(output.getParent())) {
      assertThat(files.toList()).containsExactly(output);
    }
  }

  private static List<ModuleFacts> readFacts(Path root, List<Path> jars) {
    return new Workspace(root)
      .read(jars, "read")
      .stream()
      .map(WorkspaceModule::facts)
      .sorted(Comparator.comparing(ModuleFacts::module))
      .toList();
  }

  private Path writeModule(String module, String... requires) throws IOException {
    return writeModuleTo(this.tempDir, module, requires);
  }

  private static Path writeModuleTo(Path root, String module, String... requires) throws IOException {
    var source = root.resolve(module).resolve("src/main/java");
    Files.createDirectories(source);
    var directives = new StringBuilder();
    for (var required : requires) {
      directives.append("  requires ").append(required).append(";\n");
    }
    Files.writeString(source.resolve("module-info.java"), "module " + module + " {\n" + directives + "}\n");
    return root;
  }

  private Path compileFakeBomDep(String module) throws IOException {
    var source = this.tempDir.resolve("fake-dep").resolve("module-info.java");
    Files.createDirectories(source.getParent());
    Files.writeString(source, "module " + module + " {\n}\n");
    var output = this.tempDir.resolve("fake-dep-out");
    Files.createDirectories(output);
    var javac = ToolProvider.findFirst("javac").orElseThrow();
    var out = new StringWriter();
    var err = new StringWriter();
    var code = javac.run(new PrintWriter(out), new PrintWriter(err), "-d", output.toString(), source.toString());
    assertThat(code).as("javac of the fake BOM dep: %s%s", out, err).isZero();
    return output;
  }

  private Path compileFakeAnnotatedDep() throws IOException {
    var source = this.tempDir.resolve("fake-annotated-dep/src");
    var annotations = source.resolve("com/example/annotations");
    Files.createDirectories(annotations);
    Files.writeString(
      source.resolve("module-info.java"),
      """
      module fake.bom.dep {
        exports com.example.annotations;
      }
      """
    );
    Files.writeString(
      annotations.resolve("Marker.java"),
      """
      package com.example.annotations;

      import java.lang.annotation.ElementType;
      import java.lang.annotation.Target;

      @Target(ElementType.MODULE)
      public @interface Marker {}
      """
    );
    var output = this.tempDir.resolve("fake-annotated-dep-out");
    Files.createDirectories(output);
    var javac = ToolProvider.findFirst("javac").orElseThrow();
    var out = new StringWriter();
    var err = new StringWriter();
    var code = javac.run(
      new PrintWriter(out),
      new PrintWriter(err),
      "-d",
      output.toString(),
      source.resolve("module-info.java").toString(),
      annotations.resolve("Marker.java").toString()
    );
    assertThat(code).as("javac of the fake annotated dep: %s%s", out, err).isZero();
    return output;
  }
}
