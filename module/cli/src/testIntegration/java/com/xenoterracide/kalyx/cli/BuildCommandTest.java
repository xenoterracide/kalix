// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.engine.it.SampleProjects;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildCommandTest {

  private static final String CANONICAL_LOCK = ".local/share/klx/kalyx.lock";

  @TempDir
  private Path tempDir;

  @Test
  void runBuildWithoutALockResolvesTheBomAndWritesNoLock() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
    assertThat(root.resolve("kalyx.lock")).doesNotExist();

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertSampleClasses(root);
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void runBuildWithoutALockResolvesTheBomIntoAnEmptyCacheAndWritesNoLock()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var root = SampleProjects.writeTo(this.tempDir.resolve("project"));
    var cache = Files.createDirectory(this.tempDir.resolve("cold-cache"));
    assertThat(cache.toFile()).isEmptyDirectory();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();

    var outcome = CliProcess.run(cache, "build", root.toString());

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertSampleClasses(root);
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void runBuildResolvesThroughACachePathWithSpaces()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var root = SampleProjects.writeTo(this.tempDir.resolve("pr229 project"));
    var cache = Files.createDirectory(this.tempDir.resolve("pr229 cache"));

    var outcome = CliProcess.run(cache, "build", root.toString());

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertSampleClasses(root);
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildResolvesADeclaredPinFromTheRunningImage() throws IOException {
    var root = SampleProjects.writeImagePinnedTo(this.tempDir.resolve("image"));

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.model/classes/com/example/model/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.model/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildSeedsARelocationForADeclaredPinThatJigCannotLocate()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var root = SampleProjects.writeStaxTo(this.tempDir.resolve("stax"));
    var cache = Files.createDirectory(this.tempDir.resolve("stax-cache"));

    var outcome = CliProcess.run(cache, "build", root.toString());

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.stax/classes/com/example/stax/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.stax/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildResolvesADeclaredOnlyBomOnAColdCache()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var root = SampleProjects.writeStaxOnlyTo(this.tempDir.resolve("stax-only"));
    var cache = Files.createDirectory(this.tempDir.resolve("stax-only-cache"));

    var outcome = CliProcess.run(cache, "build", root.toString());

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.stax/classes/com/example/stax/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.stax/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildResolvesABomWhosePinsAllComeFromTheRunningImage() throws IOException {
    var root = SampleProjects.writeImageOnlyTo(this.tempDir.resolve("image-only"));

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.model/classes/com/example/model/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.model/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void runBuildIgnoresALegacyRootLock() throws IOException {
    var root = SampleProjects.writeTo(this.tempDir);
    var legacyLock = root.resolve("kalyx.lock");
    Files.writeString(legacyLock, "{ not valid lock syntax\n");
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertSampleClasses(root);
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
    assertThat(legacyLock).hasContent("{ not valid lock syntax\n");
  }

  @Test
  void buildCompilesWorkspaceSiblingsInDependencyOrder() throws IOException {
    var root = SampleProjects.writeSiblingsTo(this.tempDir);

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.dep/classes/com/example/dep/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.provider/classes/com/example/provider/Text.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildDiscoversSubprojectsInsideAContainerDirectory() throws IOException {
    var root = SampleProjects.writeNestedTo(this.tempDir.resolve("nested"));

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/modules/com.example.nested/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  @Test
  void buildCompilesTheSubprojectsThePomDeclares() throws IOException {
    var root = SampleProjects.writeNestedTo(this.tempDir.resolve("declared"), SampleProjects.DECLARED_POM);

    var exit = Main.execute("build", root.toString());

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/modules/com.example.nested/classes/module-info.class")).isRegularFile();
    assertThat(root.resolve(CANONICAL_LOCK)).doesNotExist();
  }

  private static void assertSampleClasses(Path root) {
    var classes = root.resolve("out/com.example.app/classes");
    assertThat(classes.resolve("com/example/app/Greeter.class")).isRegularFile();
    assertThat(classes.resolve("module-info.class")).isRegularFile();
  }
}
