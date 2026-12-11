// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/**
 * The fork tests' parked child: publishes its pid atomically — the interrupter acts on the
 * file's existence, so the pid must never be observable before it is whole — then sleeps a
 * bounded time, so any child the interrupt test fails to kill still reaps itself.
 */
final class SleepingChild {

  private SleepingChild() {}

  // CHECKSTYLE.OFF: UncommentedMain
  // the fork tests need a child to interrupt: this class exists to be run, not debugged
  public static void main(String[] args) throws IOException, InterruptedException {
    var pidFile = Path.of(args[0]);
    var pending = pidFile.resolveSibling(pidFile.getFileName() + ".pending");
    Files.writeString(pending, Long.toString(ProcessHandle.current().pid()));
    Files.move(pending, pidFile, StandardCopyOption.ATOMIC_MOVE);
    Thread.sleep(Duration.ofSeconds(30));
  }
  // CHECKSTYLE.ON: UncommentedMain
}
