// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.xenoterracide.kalyx.lock.it.SampleProjects;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildCommandIT {

  @TempDir
  private Path tempDir;

  @Test
  void buildCompilesTheSampleModuleIntoItsOutClassesDir() throws Exception {
    var root = SampleProjects.writeTo(this.tempDir);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "build", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    var classes = root.resolve("out/com.example.app/classes");
    assertThat(classes.resolve("com/example/app/Greeter.class")).isRegularFile();
    assertThat(classes.resolve("module-info.class")).isRegularFile();
  }

  @Test
  void buildCompilesWorkspaceSiblingsInDependencyOrder() throws Exception {
    var root = SampleProjects.writeSiblingsTo(this.tempDir);
    assertThat(Main.run(new String[] { "lock", root.toString() })).isEqualTo(ExitCode.OK.value());

    var exit = Main.run(new String[] { "build", root.toString() });

    assertThat(exit).isEqualTo(ExitCode.OK.value());
    assertThat(root.resolve("out/com.example.dep/classes/com/example/dep/Greeter.class")).isRegularFile();
    assertThat(root.resolve("out/com.example.provider/classes/com/example/provider/Text.class")).isRegularFile();
  }
}
