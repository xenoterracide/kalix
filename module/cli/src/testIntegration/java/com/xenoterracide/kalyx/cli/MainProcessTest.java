// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainProcessTest {

  @TempDir
  private Path tempDir;

  @Test
  void theRealProcessReportsTheBuildsVersion()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var outcome = CliProcess.run(this.tempDir, "--version");

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertThat(outcome.output()).containsPattern("[0-9]+\\.[0-9]+\\.[0-9]+");
  }

  @Test
  void theRealProcessPrintsItsUsageOnHelp()
    throws IOException, ExecutionException, InterruptedException, TimeoutException
  {
    var outcome = CliProcess.run(this.tempDir, "--help");

    assertThat(outcome.exit()).as(outcome.output()).isEqualTo(ExitCode.OK.value());
    assertThat(outcome.output()).contains("Usage:").contains("build");
  }
}
