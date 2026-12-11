// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForkToolsIT {

  private static final String MODULE = "com.example.app";

  /** the bound on waiting for a child to park: a JVM start on a slow CI machine. */
  private static final Duration PARK_BOUND = Duration.ofSeconds(10);

  /** the bound on waiting for a destroyed child's death: the JVM's reaper is prompt. */
  private static final Duration DEATH_BOUND = Duration.ofSeconds(5);

  @TempDir
  private Path tempDir;

  @Test
  void runDestroysTheForkAndFailsWhenTheWaitIsInterrupted() throws IOException, InterruptedException {
    var main = Thread.currentThread();
    var pidFile = this.tempDir.resolve("child.pid");
    var interrupter = Thread.ofPlatform().start(() -> interruptWhenParked(main, pidFile));
    var command = List.of(javaBinary(), "-cp", testClasses(), SleepingChild.class.getName(), pidFile.toString());

    assertThatThrownBy(() -> ForkTools.run(command, MODULE, Duration.ofSeconds(30)))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("interrupted while waiting for the suite fork of " + MODULE)
      .hasRootCauseInstanceOf(InterruptedException.class);
    // the restore is the engine's contract with upstream shutdown logic
    assertThat(Thread.interrupted()).isTrue();
    while (interrupter.isAlive()) {
      interrupter.join();
    }
    awaitDeath(pidFile);
  }

  @Test
  void runFailsNamingTheBinaryWhenTheChildCannotBeForked() {
    var missing = this.tempDir.resolve("no-such-binary").toString();

    assertThatThrownBy(() -> ForkTools.run(List.of(missing), MODULE, Duration.ofSeconds(5)))
      .isInstanceOf(UncheckedIOException.class)
      .hasMessage("could not fork " + missing);
  }

  @Test
  void runCarriesTheWholeDrainWhenTheForkFails() {
    var command = List.of(javaBinary(), "-cp", testClasses(), ChattyChild.class.getName());

    assertThatThrownBy(() -> ForkTools.run(command, MODULE, Duration.ofSeconds(30)))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("suite run failed (exit 1)")
      .hasMessageContaining(ChattyChild.SENTINEL);
  }

  @Test
  void runFailsWithinTheDrainBoundWhenADescendantHoldsTheOutputPipe() {
    var command = List.of(javaBinary(), "-cp", testClasses(), LingeringChild.class.getName(), "30");
    var start = System.nanoTime();

    assertThatThrownBy(() -> ForkTools.run(command, MODULE, Duration.ofSeconds(30)))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("did not finish within")
      .hasMessageContaining("a lingering descendant holds the output pipe");

    // the drain is bounded well under the descendant's own 30s sleep: unbounded, this waits it out
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(15));
  }

  private static void interruptWhenParked(Thread main, Path pidFile) {
    try {
      if (fileAppears(pidFile, PARK_BOUND)) {
        main.interrupt();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private static boolean fileAppears(Path file, Duration bound) throws InterruptedException {
    var deadline = System.nanoTime() + bound.toNanos();
    while (System.nanoTime() < deadline) {
      if (Files.exists(file)) {
        return true;
      }
      Thread.sleep(Duration.ofMillis(20));
    }
    return false;
  }

  private static void awaitDeath(Path pidFile) throws IOException, InterruptedException {
    var pid = Long.parseLong(Files.readString(pidFile).trim());
    var deadline = System.nanoTime() + DEATH_BOUND.toNanos();
    while (alive(pid) && System.nanoTime() < deadline) {
      Thread.sleep(Duration.ofMillis(20));
    }
    assertThat(alive(pid)).as("the fork's child of pid %d is dead", pid).isFalse();
  }

  private static boolean alive(long pid) {
    return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
  }

  private static String javaBinary() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toAbsolutePath().toString();
  }

  private static String testClasses() {
    try {
      var location = SleepingChild.class.getProtectionDomain().getCodeSource().getLocation();
      return Path.of(location.toURI()).toString();
    } catch (URISyntaxException e) {
      throw new IllegalStateException("could not locate the forked child's classes", e);
    }
  }
}
