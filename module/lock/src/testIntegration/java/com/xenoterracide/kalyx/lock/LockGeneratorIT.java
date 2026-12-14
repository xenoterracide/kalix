// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.lock.it.SampleProjects;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LockGeneratorIT {

  private static final Pattern LANG3_DEPENDENCY = Pattern.compile(
    "(?s)\\s*<dependency>\\s*<groupId>org\\.apache\\.commons</groupId>.*?</dependency>"
  );

  @TempDir
  private Path tempDir;

  @Test
  void generatesTheProductClosureOfTheCanonicalSampleProject() throws Exception {
    var root = SampleProjects.writeTo(this.tempDir);

    var lock = new LockGenerator(JigTool.locate()).generate(root, root.resolve(".config/klx/pom.xml"));

    assertThat(lock.find("product", "org.apache.commons.lang3")).hasValueSatisfying(pin -> {
      assertThat(pin.group()).isEqualTo("org.apache.commons");
      assertThat(pin.artifact()).isEqualTo("commons-lang3");
      assertThat(pin.version()).isEqualTo("3.18.0");
      assertThat(pin.sha256()).isEqualTo("4eeeae8d20c078abb64b015ec158add383ac581571cddc45c68f0c9ae0230720");
      assertThat(pin.keyId()).isEmpty();
      assertThat(pin.advisory()).isEqualTo(AdvisoryState.OK);
    });
    assertThat(lock.find("product", "org.junit.jupiter")).hasValueSatisfying(pin -> {
      assertThat(pin.group()).isEqualTo("org.junit.jupiter");
      assertThat(pin.artifact()).isEqualTo("junit-jupiter");
      assertThat(pin.version()).isEqualTo("6.1.3");
    });
    assertThat(lock.find("product", "org.junit.platform.console")).hasValueSatisfying(pin -> {
      assertThat(pin.group()).isEqualTo("org.junit.platform");
      assertThat(pin.artifact()).isEqualTo("junit-platform-console");
      assertThat(pin.version()).isEqualTo("6.1.3");
    });
    assertThat(lock.find("product", "org.junit.jupiter.api")).isPresent();
    assertThat(lock.find("product", "org.junit.platform.launcher")).isPresent();
    assertThat(lock.find("product", "org.opentest4j")).isPresent();
    // compile-time closure: requires static transitive modules must be pinned too
    assertThat(lock.find("product", "org.apiguardian.api")).isPresent();
    assertThat(lock.find("product", "org.jspecify")).isPresent();
    assertThat(lock.artifacts()).isNotEmpty();
    assertThat(lock.artifacts()).allSatisfy(pin -> {
      assertThat(pin.scope()).isEqualTo("product");
      assertThat(pin.sha256()).matches("[0-9a-f]{64}");
      assertThat(pin.keyId()).isEmpty();
      assertThat(pin.advisory()).isEqualTo(AdvisoryState.OK);
    });
  }

  @Test
  void failsNamingTheModuleWhenADescriptorRequiresOutsideTheBom() throws Exception {
    var root = SampleProjects.writeTo(this.tempDir);
    var bom = root.resolve(".config/klx/pom.xml");
    var pruned = LANG3_DEPENDENCY.matcher(Files.readString(bom)).replaceFirst("");
    assertThat(pruned).doesNotContain("commons-lang3");
    var copy = root.resolve(".config/klx/pom-no-lang3.xml");
    Files.writeString(copy, pruned);

    assertThatThrownBy(() -> new LockGenerator(JigTool.locate()).generate(root, copy))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("org.apache.commons.lang3")
      .hasMessageContaining("no BOM constraint");
  }

  @Test
  void locksCleanWhenADescriptorRequiresAJdkModule() throws Exception {
    var root = SampleProjects.writeTo(this.tempDir);
    var descriptor = root.resolve("src/com.example.app/main/java/module-info.java");
    Files.writeString(
      descriptor,
      Files.readString(descriptor).replace(
        "requires org.apache.commons.lang3;",
        "requires org.apache.commons.lang3;\n  requires java.logging;"
      )
    );

    var lock = new LockGenerator(JigTool.locate()).generate(root, root.resolve(".config/klx/pom.xml"));

    assertThat(lock.find("product", "org.apache.commons.lang3")).isPresent();
    assertThat(lock.find("product", "java.logging")).isEmpty();
  }

  @Test
  void locksCleanWhenAModuleRequiresAWorkspaceSibling() throws Exception {
    var root = SampleProjects.writeSiblingsTo(this.tempDir);

    var lock = new LockGenerator(JigTool.locate()).generate(root, root.resolve(".config/klx/pom.xml"));

    // externals-only pinning unchanged: the workspace compiles the sibling, so it carries no GAV
    assertThat(lock.find("product", "com.example.provider")).isEmpty();
    assertThat(lock.find("product", "org.apache.commons.lang3")).isPresent();
    assertThat(lock.find("product", "org.junit.jupiter")).isPresent();
  }
}
