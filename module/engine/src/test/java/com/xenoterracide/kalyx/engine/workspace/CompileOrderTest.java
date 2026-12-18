// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CompileOrderTest {

  @Test
  void ordersDependenciesBeforeDependents() {
    var modules = List.of(
      module("com.example.dep", "com.example.dep", "com.example.provider"),
      module("com.example.provider", "com.example.provider")
    );

    assertThat(Workspace.compileOrder(modules))
      .extracting(WorkspaceModule::dir)
      .containsExactly("com.example.provider", "com.example.dep");
  }

  @Test
  void ordersThroughIndirectDependencies() {
    var modules = List.of(
      module("com.example.top", "com.example.top", "com.example.middle"),
      module("com.example.middle", "com.example.middle", "com.example.bottom"),
      module("com.example.bottom", "com.example.bottom")
    );

    assertThat(Workspace.compileOrder(modules))
      .extracting(WorkspaceModule::dir)
      .containsExactly("com.example.bottom", "com.example.middle", "com.example.top");
  }

  @Test
  void keepsDirectoryOrderWhenNoModuleRequiresAnother() {
    var modules = List.of(module("a", "com.example.zed"), module("b", "com.example.aye"));

    assertThat(Workspace.compileOrder(modules)).extracting(WorkspaceModule::dir).containsExactly("a", "b");
  }

  @Test
  void skipsRequiresOutsideTheWorkspace() {
    var modules = List.of(module("com.example.app", "com.example.app", "java.logging", "org.apache.commons.lang3"));

    assertThat(Workspace.compileOrder(modules)).extracting(WorkspaceModule::dir).containsExactly("com.example.app");
  }

  @Test
  void visitsEachDependencyOnceInADiamond() {
    var modules = List.of(
      module("com.example.left", "com.example.left", "com.example.bottom"),
      module("com.example.right", "com.example.right", "com.example.bottom"),
      module("com.example.bottom", "com.example.bottom")
    );

    assertThat(Workspace.compileOrder(modules))
      .extracting(WorkspaceModule::dir)
      .containsExactly("com.example.bottom", "com.example.left", "com.example.right");
  }

  @Test
  void failsLoudlyWhenWorkspaceRequiresFormACycle() {
    var modules = List.of(
      module("com.example.alpha", "com.example.alpha", "com.example.beta"),
      module("com.example.beta", "com.example.beta", "com.example.alpha")
    );

    // the guard's own contract: whatever feeds it, the sort must fail loud, never loop
    assertThatThrownBy(() -> Workspace.compileOrder(modules))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("requires cycle in the workspace: com.example.alpha -> com.example.beta -> com.example.alpha");
  }

  private static WorkspaceModule module(String dir, String module, String... requires) {
    return new WorkspaceModule(dir, Path.of("src", dir, "main/java"), new ModuleFacts(module, List.of(requires)));
  }
}
