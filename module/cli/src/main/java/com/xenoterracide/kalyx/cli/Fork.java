// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A suite's forked JVM: the merged output is drained concurrently with a bounded wait, so a
 * child that fills the pipe buffer and wedges cannot deadlock the parent — untrusted suite
 * code can never hang the verb.
 */
final class Fork {

  /** how long the parent waits for the output reader after killing a wedged fork. */
  private static final Duration READER_JOIN_BOUND = Duration.ofSeconds(5);

  private Fork() {}

  /**
   * Runs the command in a fresh JVM and waits, bounded, for its exit.
   *
   * @param command the launcher command, the JVM binary first
   * @param module the suite's module, naming the fork in every error
   * @param timeout the bound on the fork's lifetime, must be positive
   * @throws IllegalStateException when the fork does not exit within the timeout, naming the
   *         suite and the timeout, exits nonzero, with its output, or the wait is interrupted,
   *         after the fork is destroyed
   * @throws UncheckedIOException when the JVM cannot be forked or its output cannot be read
   */
  static void run(List<String> command, String module, Duration timeout) {
    var process = start(command);
    var output = new AtomicReference<String>();
    var readFailure = new AtomicReference<IOException>();
    // the drain must be concurrent with the wait: a sequential reader hands a wedged child
    // the parent itself
    var reader = Thread.ofPlatform()
      .daemon()
      .start(() -> readInto(process, output, readFailure));
    try {
      if (!process.waitFor(timeout)) {
        process.destroyForcibly();
        joinBriefly(reader);
        throw new IllegalStateException("the suite of " + module + " did not exit within " + timeout);
      }
      complete(process, reader, readFailure, output);
    } catch (InterruptedException e) {
      // the parent is going down: an abandoned fork must not outlive its waiter
      process.destroyForcibly();
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while waiting for the suite fork of " + module, e);
    }
  }

  /**
   * Starts the forked JVM with its output merged.
   *
   * @param command the launcher command, the JVM binary first
   * @return the started child
   * @throws UncheckedIOException when the JVM cannot be forked
   */
  private static Process start(List<String> command) {
    try {
      return new ProcessBuilder(command).redirectErrorStream(true).start();
    } catch (IOException e) {
      throw new UncheckedIOException("could not fork " + command.getFirst(), e);
    }
  }

  /**
   * Completes an exited fork: joins the reader, surfaces a failed drain, and fails on a nonzero
   * exit with the drained output.
   *
   * @param process the exited fork
   * @param reader the fork's drain thread
   * @param readFailure the drain's captured failure
   * @param output the drained output
   * @throws InterruptedException when the join is interrupted
   */
  private static void complete(
    Process process,
    Thread reader,
    AtomicReference<IOException> readFailure,
    AtomicReference<String> output
  ) throws InterruptedException {
    joinReader(reader);
    var failure = readFailure.get();
    if (failure != null) {
      throw new UncheckedIOException("could not read the suite fork's output", failure);
    }
    var exit = process.exitValue();
    if (exit != 0) {
      throw new IllegalStateException("suite run failed (exit " + exit + "):\n" + output.get());
    }
  }

  /**
   * Drains the fork's merged output on the reader's own thread; a reading failure is captured
   * for the waiting thread to rethrow.
   *
   * @param process the forked suite
   * @param output the drained output, set at end-of-stream
   * @param readFailure the reading failure, set when the stream cannot be read
   */
  private static void readInto(
    Process process,
    AtomicReference<String> output,
    AtomicReference<IOException> readFailure
  ) {
    try (var input = process.getInputStream()) {
      output.set(new String(input.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException e) {
      readFailure.set(e);
    }
  }

  private static void joinReader(Thread reader) throws InterruptedException {
    while (reader.isAlive()) {
      reader.join();
    }
  }

  private static void joinBriefly(Thread reader) throws InterruptedException {
    var deadline = System.nanoTime() + READER_JOIN_BOUND.toNanos();
    while (reader.isAlive()) {
      var remaining = deadline - System.nanoTime();
      if (remaining <= 0) {
        return;
      }
      reader.join(Duration.ofNanos(remaining));
    }
  }
}
