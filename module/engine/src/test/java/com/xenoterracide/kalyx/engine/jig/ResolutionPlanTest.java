// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.engine.lock.ResolutionPlan;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResolutionPlanTest {

  @TempDir
  private Path tempDir;

  @Test
  void resolveMapsTheProjectBomAndResolvesItsModule() throws Exception {
    writeBom();
    var jar = this.tempDir.resolve("commons-lang3-3.18.0.jar");
    var lookupArgs = new AtomicReference<List<String>>();
    var resolveArgs = new AtomicReference<List<String>>();
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "unlocked-plan";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var arguments = List.of(args);
        if (arguments.contains("--lookup-module")) {
          lookupArgs.set(arguments);
          out.println("org.apache.commons.lang3");
          return 0;
        }
        resolveArgs.set(arguments);
        argfile.set(writeArgfile(arguments, jar));
        return 0;
      }
    };

    try (
      var resolution = new ResolutionPlan(
        new JigTool(tool),
        new RelocationSeed(this.tempDir.resolve("locations"))
      ).resolve(this.tempDir)
    ) {
      assertThat(resolution.modulePath()).containsExactly(jar);
      assertThat(resolution.addModules()).containsExactly("org.apache.commons.lang3");
      assertThat(resolution.argfile()).isEqualTo(argfile.get());
      assertThat(argfile.get()).exists();
    }

    assertThat(argfile.get()).doesNotExist();
    assertThat(lookupArgs.get()).containsExactly(
      "--lookup-module",
      "pkg:maven/org.apache.commons/commons-lang3@3.18.0"
    );
    assertThat(resolveArgs.get()).containsExactly(
      "--add-requires",
      "org.apache.commons.lang3@3.18.0",
      "--compile-time",
      "--resolve-options",
      "module-path,add-modules",
      "--write-argfile",
      argfile.get().toString()
    );
  }

  @Test
  void planKeepsTheBomBesideItsResolution() throws Exception {
    writeBom();
    var jar = this.tempDir.resolve("commons-lang3-3.18.0.jar");
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "plan-holder";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var arguments = List.of(args);
        if (arguments.contains("--lookup-module")) {
          out.println("org.apache.commons.lang3");
          return 0;
        }
        argfile.set(writeArgfile(arguments, jar));
        return 0;
      }
    };

    try (
      var plan = new ResolutionPlan(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations"))).plan(
        this.tempDir
      )
    ) {
      assertThat(plan.bom().constraints()).containsExactly(
        new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0")
      );
      assertThat(plan.bom().subprojects()).isEmpty();
      assertThat(plan.resolution().modulePath()).containsExactly(jar);
      assertThat(argfile.get()).exists();
    }

    assertThat(argfile.get()).doesNotExist();
  }

  @Test
  void resolveRejectsABomEntryThatJigCannotMap() throws Exception {
    writeBom();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "unmapped-coordinate";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        return 0;
      }
    };

    assertThatThrownBy(() ->
      new ResolutionPlan(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations"))).resolve(this.tempDir)
    )
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("jig could not map org.apache.commons:commons-lang3:3.18.0 to a module");
  }

  @Test
  void resolveSkipsTheLookupOfAPinThatDeclaresItsModuleName() throws Exception {
    writeBomWithADeclaredName();
    var jar = this.tempDir.resolve("commons-lang3-3.18.0.jar");
    var lookups = new ArrayList<List<String>>();
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "declared-name";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var arguments = List.of(args);
        if (!arguments.contains("--lookup-module")) {
          argfile.set(writeArgfile(arguments, jar));
          return 0;
        }
        lookups.add(arguments);
        out.println("org.apache.commons.lang3");
        return 0;
      }
    };

    try (
      var resolution = new ResolutionPlan(
        new JigTool(tool),
        new RelocationSeed(this.tempDir.resolve("locations"))
      ).resolve(this.tempDir)
    ) {
      assertThat(resolution.addModules()).containsExactly("org.apache.commons.lang3", "org.apache.maven.v3.model");
      assertThat(resolution.modulePath()).hasSize(2);
      assertThat(resolution.modulePath().get(1).getFileName().toString()).isEqualTo("maven-model-3.10.2.jar");
    }

    assertThat(lookups).hasSize(1);
    assertThat(lookups.get(0)).containsExactly("--lookup-module", "pkg:maven/org.apache.commons/commons-lang3@3.18.0");
  }

  @Test
  void resolveRejectsABomThatMapsTwoEntriesToOneModule() throws Exception {
    writeBomWithADuplicatedName();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "never-consulted";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        return 0;
      }
    };

    assertThatThrownBy(() ->
      new ResolutionPlan(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations"))).resolve(this.tempDir)
    )
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("the BOM maps two entries to module org.apache.maven.v3.model");
  }

  private static Path writeArgfile(List<String> arguments, Path jar) {
    var file = Path.of(arguments.get(arguments.indexOf("--write-argfile") + 1));
    try {
      Files.writeString(file, "--module-path\n" + jar + "\n--add-modules\norg.apache.commons.lang3\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return file;
  }

  private void writeBom() throws IOException {
    var config = Files.createDirectories(this.tempDir.resolve(".config/klx"));
    Files.writeString(
      config.resolve("pom.xml"),
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <dependencyManagement>
          <dependencies>
            <dependency>
              <groupId>org.apache.commons</groupId>
              <artifactId>commons-lang3</artifactId>
              <version>3.18.0</version>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """
    );
  }

  private void writeBomWithADeclaredName() throws IOException {
    var config = Files.createDirectories(this.tempDir.resolve(".config/klx"));
    Files.writeString(
      config.resolve("pom.xml"),
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <dependencyManagement>
          <dependencies>
            <dependency>
              <groupId>org.apache.commons</groupId>
              <artifactId>commons-lang3</artifactId>
              <version>3.18.0</version>
            </dependency>
            <dependency>
              <groupId>org.apache.maven</groupId>
              <artifactId>maven-model</artifactId>
              <version>3.10.2</version>
              <classifier>org.apache.maven.v3.model</classifier>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """
    );
  }

  private void writeBomWithADuplicatedName() throws IOException {
    var config = Files.createDirectories(this.tempDir.resolve(".config/klx"));
    Files.writeString(
      config.resolve("pom.xml"),
      """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <dependencyManagement>
          <dependencies>
            <dependency>
              <groupId>org.apache.maven</groupId>
              <artifactId>maven-model</artifactId>
              <version>3.10.2</version>
              <classifier>org.apache.maven.v3.model</classifier>
            </dependency>
            <dependency>
              <groupId>org.example</groupId>
              <artifactId>also-model</artifactId>
              <version>1.0.0</version>
              <classifier>org.apache.maven.v3.model</classifier>
            </dependency>
          </dependencies>
        </dependencyManagement>
      </project>
      """
    );
  }
}
