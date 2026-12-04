// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.lock.DescriptorReader.WorkspaceDescriptor;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DescriptorReaderTest {

  @TempDir
  private Path tempDir;

  @Test
  void readReturnsFactsExcludingJavaBase() throws Exception {
    var root = this.writeModule("com.example.app", "java.logging");

    var facts = DescriptorReader.read(root, List.of());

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

    var facts = DescriptorReader.read(root, List.of());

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

    var facts = DescriptorReader.read(root, List.of(dep));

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

    var facts = DescriptorReader.read(root, List.of());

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

    var descriptors = DescriptorReader.readWorkspace(root, List.of());

    assertThat(descriptors).extracting(WorkspaceDescriptor::dir).containsExactly("com.example.app", "com.example.util");
    assertThat(descriptors)
      .filteredOn(descriptor -> descriptor.dir().equals("com.example.util"))
      .singleElement()
      .satisfies(descriptor -> {
        assertThat(descriptor.facts().module()).isEqualTo("com.example.util");
        assertThat(descriptor.facts().requires()).containsExactly("com.example.app");
      });
  }

  @Test
  void readWorkspaceAssociatesTheDeclaredModuleNotTheDirName() throws Exception {
    var root = this.tempDir;
    writeModuleTo(root, "com.example.app", "java.logging");
    var renamed = root.resolve("src/renamed/main/java");
    Files.createDirectories(renamed);
    Files.writeString(
      renamed.resolve("module-info.java"),
      "module com.example.util {\n  requires com.example.app;\n}\n"
    );

    var descriptors = DescriptorReader.readWorkspace(root, List.of());

    assertThat(descriptors).extracting(WorkspaceDescriptor::dir).containsExactly("com.example.app", "renamed");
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
    var twin = root.resolve("src/com.example.twin/main/java");
    Files.createDirectories(twin);
    Files.writeString(twin.resolve("module-info.java"), "module com.example.app {\n}\n");

    assertThatThrownBy(() -> DescriptorReader.readWorkspace(root, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("two source directories declare module com.example.app");
  }

  @Test
  void readFailsWhenNoDescriptorsExist() {
    assertThatThrownBy(() -> DescriptorReader.read(this.tempDir, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining(this.tempDir.resolve("src").toString());
  }

  @Test
  void readFailsWithDiagnosticsOnABrokenDescriptor() throws Exception {
    var root = this.writeModule("com.example.app", ";; broken");

    assertThatThrownBy(() -> DescriptorReader.read(root, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("error");
  }

  @Test
  void readFailsWhenSrcHoldsNoDescriptors() throws Exception {
    var root = this.tempDir.resolve("no-modules");
    Files.createDirectories(root.resolve("src/com.example.app/main/java"));

    assertThatThrownBy(() -> DescriptorReader.read(root, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("module-info.java");
  }

  @Test
  void readFailsWhenADeclarationIsMissingFromTheSource() throws Exception {
    var source = this.tempDir.resolve("src/com.example.app/main/java");
    Files.createDirectories(source);
    Files.writeString(source.resolve("module-info.java"), "// no declaration\n");

    assertThatThrownBy(() -> DescriptorReader.read(this.tempDir, List.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("no module declaration");
  }

  @Test
  void jarModuleNameFailsWhenTheJarCannotBeOpened() {
    assertThatThrownBy(() -> DescriptorReader.jarModuleName(this.tempDir.resolve("no-such.jar")))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessageContaining("no-such.jar");
  }

  private Path writeModule(String module, String... requires) throws IOException {
    return writeModuleTo(this.tempDir, module, requires);
  }

  private static Path writeModuleTo(Path root, String module, String... requires) throws IOException {
    var source = root.resolve("src").resolve(module).resolve("main/java");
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
    var code = javac.run(
      new PrintWriter(out),
      new PrintWriter(new StringWriter()),
      "-d",
      output.toString(),
      source.toString()
    );
    assertThat(code).as("javac of the fake BOM dep: %s", out).isZero();
    return output;
  }
}
