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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A suite's forked JVM: the merged output is drained concurrently with a bounded wait, so a
 * child that fills the pipe buffer and wedges cannot deadlock the parent — untrusted suite
 * code can never hang the verb, not even by dying while a descendant inherits the pipe.
 */
final class ForkTools {

  /** how long the parent waits for the output reader after killing a wedged fork. */
  private static final Duration READER_JOIN_BOUND = Duration.ofSeconds(5);

  private static final Logger LOG = LogManager.getLogger();

  private ForkTools() {}

  /**
   * Runs the command in a fresh JVM and waits, bounded, for its exit.
   *
   * @param command the launcher command, the JVM binary first
   * @param module the suite's module, naming the fork in every error
   * @param timeout the bound on the fork's lifetime, must be positive
   * @throws IllegalStateException when the fork does not exit within the timeout, naming the
   *         suite and the timeout, exits nonzero, with its output, the wait is interrupted, or
   *         its output drain outlives {@link #READER_JOIN_BOUND} after the fork's exit — a
   *         lingering descendant holds the pipe — after the fork is destroyed where it applies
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
        failTimedOut(process, reader, module, timeout);
      }
      complete(process, reader, readFailure, output, module);
    } catch (InterruptedException e) {
      // the parent is going down: an abandoned fork must not outlive its waiter
      process.destroyForcibly();
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while waiting for the suite fork of " + module, e);
    }
  }

  /**
   * Fails a fork that outlived its bound: the fork is destroyed, the reader abandoned to its
   * pipe, and the failure names the suite and the bound.
   *
   * @param process the fork that did not exit in time
   * @param reader the fork's drain thread
   * @param module the suite's module, naming the error
   * @param timeout the bound the fork outlived
   * @throws InterruptedException when the reader join is interrupted
   */
  private static void failTimedOut(
    Process process,
    Thread reader,
    String module,
    Duration timeout
  ) throws InterruptedException {
    LOG.debug("the fork of {} did not exit within {}: destroying it", module, timeout);
    process.destroyForcibly();
    // the destroyed fork is dead, so a still-blocked reader holds nothing left to report:
    // abandoned as a daemon, it dies with the pipe it is stuck on
    joinBriefly(reader);
    throw new IllegalStateException("the suite of " + module + " did not exit within " + timeout);
  }

  /**
   * Starts the forked JVM with its output merged.
   *
   * @param command the launcher command, the JVM binary first
   * @return the started child
   * @throws UncheckedIOException when the JVM cannot be forked
   */
  private static Process start(List<String> command) {
    LOG.debug("forking {}", (Object) command);
    try {
      return new ProcessBuilder(command).redirectErrorStream(true).start();
    } catch (IOException e) {
      throw new UncheckedIOException("could not fork " + command.getFirst(), e);
    }
  }

  /**
   * Completes an exited fork: joins the reader bounded, surfaces a failed drain, and fails on
   * a nonzero exit with the drained output.
   *
   * <p>The fork's exit does not close the output pipe when a descendant inherits it, so the
   * drain can outlive the fork itself: a drain that outlives {@link #READER_JOIN_BOUND} is cut
   * loose by a best-effort stream close and failed in one line, never waited out.</p>
   *
   * @param process the exited fork
   * @param reader the fork's drain thread
   * @param readFailure the drain's captured failure
   * @param output the drained output
   * @param module the suite's module, naming the error
   * @throws IllegalStateException when the drain outlives the bound — a lingering descendant
   *         holds the output pipe — or the fork exits nonzero, with its output
   * @throws InterruptedException when the join is interrupted
   */
  private static void complete(
    Process process,
    Thread reader,
    AtomicReference<IOException> readFailure,
    AtomicReference<String> output,
    String module
  ) throws InterruptedException {
    if (!joinBriefly(reader)) {
      LOG.debug("the drain of {} did not finish within {}: closing the pipe best-effort", module, READER_JOIN_BOUND);
      closeBestEffort(process);
      throw new IllegalStateException(
        "the output drain of " +
          module +
          " did not finish within " +
          READER_JOIN_BOUND +
          ": " +
          "a lingering descendant holds the output pipe"
      );
    }
    var failure = readFailure.get();
    if (failure != null) {
      throw new UncheckedIOException("could not read the suite fork's output", failure);
    }
    var exit = process.exitValue();
    LOG.debug("the fork of {} exited {}", module, exit);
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

  /**
   * Closes the fork's output stream, best-effort: the close breaks the blocked drain reader
   * loose where the platform honors it — the pipe still dies with the descendant that holds
   * it, and the abandoned daemon reader goes with it.
   *
   * @param process the exited fork
   */
  private static void closeBestEffort(Process process) {
    // CHECKSTYLE.OFF: EmptyCatchBlock
    try {
      process.getInputStream().close();
    } catch (IOException e) {
      // best-effort by design: nothing left to report can be read anyway, and a close failure
      // has no recovery — the descendant's own death closes the pipe
    }
    // CHECKSTYLE.ON: EmptyCatchBlock
  }

  /**
   * Joins the drain thread, bounded by {@link #READER_JOIN_BOUND}.
   *
   * @param reader the fork's drain thread
   * @return whether the drain finished within the bound
   * @throws InterruptedException when the join is interrupted
   */
  private static boolean joinBriefly(Thread reader) throws InterruptedException {
    var deadline = System.nanoTime() + READER_JOIN_BOUND.toNanos();
    while (reader.isAlive()) {
      var remaining = deadline - System.nanoTime();
      if (remaining <= 0) {
        return false;
      }
      reader.join(Duration.ofNanos(remaining));
    }
    return true;
  }
}
