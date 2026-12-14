// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LockGeneratorTest {

  @Test
  void coverageCheckFailsNamingTheModuleWithNoBomConstraint() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("org.apache.commons.lang3")));

    assertThatThrownBy(() -> LockGenerator.checkBomCoverage(facts, Map.of()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("org.apache.commons.lang3")
      .hasMessageContaining("no BOM constraint");
  }

  @Test
  void coverageCheckAcceptsRequiresCoveredByTheBom() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("org.apache.commons.lang3")));
    var pins = Map.<String, BomConstraint>of(
      "org.apache.commons.lang3",
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0")
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, pins)).doesNotThrowAnyException();
  }

  @Test
  void coverageCheckExemptsJdkSystemModules() {
    var facts = List.of(new ModuleFacts("com.example.app", List.of("java.logging", "org.apache.commons.lang3")));
    var pins = Map.<String, BomConstraint>of(
      "org.apache.commons.lang3",
      new BomConstraint("org.apache.commons", "commons-lang3", "3.18.0")
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, pins)).doesNotThrowAnyException();
  }

  @Test
  void coverageCheckExemptsWorkspaceSiblings() {
    var facts = List.of(
      new ModuleFacts("com.example.provider", List.of()),
      new ModuleFacts("com.example.dep", List.of("com.example.provider"))
    );

    assertThatCode(() -> LockGenerator.checkBomCoverage(facts, Map.of())).doesNotThrowAnyException();
  }
}
