// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

final class CliProcess {

  private static final Duration PROCESS_TIMEOUT = Duration.ofMinutes(5);

  private static final long OUTPUT_TIMEOUT_SECONDS = 5;

  private CliProcess() {}

  static Outcome run(Path cacheHome, String... args) throws IOException, InterruptedException {
    var command = new ArrayList<String>();
    command.add(ProcessHandle.current().info().command().orElseThrow());
    command.addAll(
      List.of(
        "--module-path",
        System.getProperty("jdk.module.path"),
        "--module",
        Main.class.getModule().getName() + "/" + Main.class.getName()
      )
    );
    command.addAll(Arrays.asList(args));
    var builder = new ProcessBuilder(command);
    builder.environment().put("XDG_CACHE_HOME", cacheHome.toAbsolutePath().normalize().toString());
    return run(builder, PROCESS_TIMEOUT);
  }

  static Outcome run(ProcessBuilder builder, Duration timeout) throws IOException, InterruptedException {
    var process = builder.redirectErrorStream(true).start();
    var output = new FutureTask<>(() -> new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    Thread.startVirtualThread(output);
    var completed = new AtomicBoolean();
    try {
      if (!process.waitFor(timeout)) {
        destroy(process);
        throw new IOException("CLI process timed out after " + timeout + "\n" + output(output));
      }
      var outcome = new Outcome(process.exitValue(), output(output));
      completed.set(true);
      return outcome;
    } finally {
      if (!completed.get()) {
        destroy(process);
        output.cancel(true);
      }
    }
  }

  private static String output(FutureTask<String> output) throws IOException, InterruptedException {
    try {
      return output.get(OUTPUT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (ExecutionException e) {
      throw new IOException("could not read CLI process output", e.getCause());
    } catch (TimeoutException e) {
      throw new IOException("timed out waiting for CLI process output", e);
    }
  }

  private static void destroy(Process process) {
    try (var descendants = process.descendants()) {
      descendants.forEach(ProcessHandle::destroyForcibly);
    }
    process.destroyForcibly();
  }

  record Outcome(int exit, String output) {}
}
