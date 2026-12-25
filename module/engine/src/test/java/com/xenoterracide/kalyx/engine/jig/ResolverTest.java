// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.spi.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResolverTest {

  private static final ModuleLookup NO_IMAGE = name -> Optional.empty();

  @TempDir
  private Path tempDir;

  @Test
  void deletesTheArgfileWhenParsingFailsAfterASuccessfulResolve() {
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "malformed-argfile";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var file = Path.of(args[List.of(args).indexOf("--write-argfile") + 1]);
        argfile.set(file);
        try {
          Files.writeString(file, "--add-modules\norg.junit.jupiter\n");
        } catch (IOException e) {
          throw new IllegalStateException("could not write the malformed argfile", e);
        }
        return 0;
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));
    var pins = Map.of("m", new BomConstraint("g", "a", "1.0"));

    assertThatThrownBy(() -> resolver.resolve(pins, NO_IMAGE))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("argfile " + argfile.get() + " lacks --module-path or its value");
    assertThat(Files.exists(argfile.get())).isFalse();
  }

  @Test
  void preservesJigFailureWhenArgfileDeletionFails() throws IOException {
    var argfile = new AtomicReference<Path>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "failing-jig";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var file = Path.of(args[List.of(args).indexOf("--write-argfile") + 1]);
        argfile.set(file);
        blockDeletion(file);
        return 1;
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));
    var pins = Map.of("m", new BomConstraint("g", "a", "1.0"));

    try {
      assertThatThrownBy(() -> resolver.resolve(pins, NO_IMAGE))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("jig resolve failed (exit 1):\n")
        .satisfies(failure -> assertThat(failure.getSuppressed()).singleElement().isInstanceOf(IOException.class));
    } finally {
      deleteBlockedArgfile(argfile.get());
    }
  }

  @Test
  void preservesProviderFailureWhenArgfileDeletionFails() throws IOException {
    var argfile = new AtomicReference<Path>();
    var providerFailure = new IllegalArgumentException("provider resolve failed");
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "throwing-jig";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var file = Path.of(args[List.of(args).indexOf("--write-argfile") + 1]);
        argfile.set(file);
        blockDeletion(file);
        throw providerFailure;
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));
    var pins = Map.of("m", new BomConstraint("g", "a", "1.0"));

    try {
      assertThatThrownBy(() -> resolver.resolve(pins, NO_IMAGE))
        .isSameAs(providerFailure)
        .satisfies(failure -> assertThat(failure.getSuppressed()).singleElement().isInstanceOf(IOException.class));
    } finally {
      deleteBlockedArgfile(argfile.get());
    }
  }

  @Test
  void resolveSkipsJigForAPinLoadedInTheImage() {
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "never-runs";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        throw new IllegalStateException("jig must not run: " + List.of(args));
      }
    };
    var jar = this.tempDir.resolve("module-1.0.jar");
    var image = new ModuleLookup() {
      @Override
      public Optional<URI> locate(String name) {
        return "m".equals(name) ? Optional.of(jar.toUri()) : Optional.empty();
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));

    var resolution = resolver.resolve(Map.of("m", new BomConstraint("g", "a", "1.0")), image);

    assertThat(resolution.modulePath()).containsExactly(jar);
    assertThat(resolution.addModules()).containsExactly("m");
    assertThat(resolution.argfile()).isNull();
  }

  @Test
  void resolveMergesTheImageJarsWithTheResolvedClosure() throws IOException {
    var resolveArgs = new AtomicReference<List<String>>();
    var argfile = new AtomicReference<Path>();
    var externalJar = this.tempDir.resolve("external-1.0.jar");
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "merged-closure";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var arguments = List.of(args);
        resolveArgs.set(arguments);
        argfile.set(writeArgfile(arguments, externalJar, "e"));
        return 0;
      }
    };
    var imageJar = this.tempDir.resolve("image-1.0.jar");
    ModuleLookup image = name -> "m".equals(name) ? Optional.of(imageJar.toUri()) : Optional.empty();
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));
    var pins = Map.of("m", new BomConstraint("g", "a", "1.0"), "e", new BomConstraint("g2", "a2", "2.0"));

    try (var resolution = resolver.resolve(pins, image)) {
      assertThat(resolution.modulePath()).containsExactly(externalJar, imageJar);
      assertThat(resolution.addModules()).containsExactly("e", "m");
      assertThat(resolution.argfile()).isEqualTo(argfile.get());
    }

    assertThat(resolveArgs.get()).contains("--add-requires", "e@2.0").doesNotContain("m@1.0");
  }

  @Test
  void resolveSeedsTheRelocationBeforeResolvingADeclaredExternal() throws IOException {
    var locations = Files.createDirectories(this.tempDir.resolve("locations"));
    var staxJar = this.tempDir.resolve("stax2-api-4.3.0.jar");
    var seededAtResolveTime = new AtomicReference<Boolean>();
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "seeded-resolve";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        var arguments = List.of(args);
        var record = locations.resolve("org/codehaus/module/org.codehaus.stax2/4.3.0/org.codehaus.stax2-4.3.0.pom");
        seededAtResolveTime.set(Files.isRegularFile(record));
        writeArgfile(arguments, staxJar, "org.codehaus.stax2");
        return 0;
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(locations));
    var pin = Map.of(
      "org.codehaus.stax2",
      new BomConstraint("org.codehaus.woodstox", "stax2-api", "4.3.0", "org.codehaus.stax2")
    );

    try (var resolution = resolver.resolve(pin, NO_IMAGE)) {
      assertThat(resolution.addModules()).containsExactly("org.codehaus.stax2");
      assertThat(seededAtResolveTime.get()).as("the record exists when jig resolves").isTrue();
    }

    assertThat(
      locations.resolve("org/codehaus/module/org.codehaus.stax2/4.3.0/org.codehaus.stax2-4.3.0.pom")
    ).isRegularFile();
  }

  @Test
  void resolveFailsClearlyWhenAnImagePinIsNotAJar() {
    var tool = new ToolProvider() {
      @Override
      public String name() {
        return "never-runs";
      }

      @Override
      public int run(PrintWriter out, PrintWriter err, String... args) {
        return 0;
      }
    };
    var resolver = new Resolver(new JigTool(tool), new RelocationSeed(this.tempDir.resolve("locations")));
    ModuleLookup image = name -> Optional.of(URI.create("jrt:/java.sql"));

    assertThatThrownBy(() -> resolver.resolve(Map.of("java.sql", new BomConstraint("g", "a", "1")), image))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("module java.sql loads from jrt:/java.sql, not a jar the BOM can pin");
  }

  private static void blockDeletion(Path argfile) {
    try {
      Files.delete(argfile);
      Files.createDirectory(argfile);
      Files.writeString(argfile.resolve("entry"), "entry");
    } catch (IOException e) {
      throw new IllegalStateException("could not block the argfile", e);
    }
  }

  private static void deleteBlockedArgfile(Path argfile) throws IOException {
    Files.delete(argfile.resolve("entry"));
    Files.delete(argfile);
  }

  private static Path writeArgfile(List<String> arguments, Path jar, String module) {
    var file = Path.of(arguments.get(arguments.indexOf("--write-argfile") + 1));
    try {
      Files.writeString(file, "--module-path\n" + jar + "\n--add-modules\n" + module + "\n");
    } catch (IOException e) {
      throw new IllegalStateException("could not write the argfile", e);
    }
    return file;
  }
}
