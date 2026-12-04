// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.xenoterracide.kalyx.lock.DescriptorReader.WorkspaceDescriptor;
import com.xenoterracide.kalyx.lock.ModuleFacts;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompileOrderTest {

  @Test
  void ordersDependenciesBeforeDependents() {
    var descriptors = List.of(
      descriptor("com.example.dep", "com.example.dep", "com.example.provider"),
      descriptor("com.example.provider", "com.example.provider")
    );

    assertThat(CompileOrder.dependencyDirs(descriptors)).containsExactly("com.example.provider", "com.example.dep");
  }

  @Test
  void ordersThroughIndirectDependencies() {
    var descriptors = List.of(
      descriptor("com.example.top", "com.example.top", "com.example.middle"),
      descriptor("com.example.middle", "com.example.middle", "com.example.bottom"),
      descriptor("com.example.bottom", "com.example.bottom")
    );

    assertThat(CompileOrder.dependencyDirs(descriptors)).containsExactly(
      "com.example.bottom",
      "com.example.middle",
      "com.example.top"
    );
  }

  @Test
  void keepsDirectoryOrderWhenNoModuleRequiresAnother() {
    var descriptors = List.of(descriptor("a", "com.example.zed"), descriptor("b", "com.example.aye"));

    assertThat(CompileOrder.dependencyDirs(descriptors)).containsExactly("a", "b");
  }

  @Test
  void skipsRequiresOutsideTheWorkspace() {
    var descriptors = List.of(
      descriptor("com.example.app", "com.example.app", "java.logging", "org.apache.commons.lang3")
    );

    assertThat(CompileOrder.dependencyDirs(descriptors)).containsExactly("com.example.app");
  }

  @Test
  void visitsEachDependencyOnceInADiamond() {
    var descriptors = List.of(
      descriptor("com.example.left", "com.example.left", "com.example.bottom"),
      descriptor("com.example.right", "com.example.right", "com.example.bottom"),
      descriptor("com.example.bottom", "com.example.bottom")
    );

    assertThat(CompileOrder.dependencyDirs(descriptors)).containsExactly(
      "com.example.bottom",
      "com.example.left",
      "com.example.right"
    );
  }

  @Test
  void failsLoudlyWhenWorkspaceRequiresFormACycle() {
    var descriptors = List.of(
      descriptor("com.example.alpha", "com.example.alpha", "com.example.beta"),
      descriptor("com.example.beta", "com.example.beta", "com.example.alpha")
    );

    // the guard's own contract: whatever feeds it, the sort must fail loud, never loop
    assertThatThrownBy(() -> CompileOrder.dependencyDirs(descriptors))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("requires cycle in the workspace: com.example.alpha -> com.example.beta -> com.example.alpha");
  }

  private static WorkspaceDescriptor descriptor(String dir, String module, String... requires) {
    return new WorkspaceDescriptor(
      dir,
      Path.of("src", dir, "main/java/module-info.java"),
      new ModuleFacts(module, List.of(requires))
    );
  }
}
