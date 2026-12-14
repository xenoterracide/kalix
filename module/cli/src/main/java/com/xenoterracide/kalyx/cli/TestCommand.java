// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.JigTool;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/**
 * The test verb's CLI adapter: the rim that hands the parser's project root to the test core.
 *
 * <p>The parser injects the annotated field after construction — the mutable-field idiom
 * picocli requires, tolerated here and nowhere else; the core sees only its immutable
 * inputs.</p>
 */
@Command(name = "test", description = "run each module's whitebox suite in a forked JVM")
final class TestCommand implements Callable<Integer> {

  // null until the parse fills it: the parser's injection target, never read by the core
  @Parameters(index = "0", paramLabel = "<project-root>")
  private @Nullable Path projectRoot;

  private final Duration forkTimeout;

  TestCommand() {
    this(TestVerb.DEFAULT_FORK_TIMEOUT);
  }

  /**
   * The forkTimeout seam: a pre-built verb carrying a tiny bound, the integration tests' way to
   * ride the full boundary without a CLI flag.
   *
   * @param forkTimeout the bound on each suite fork's lifetime
   */
  TestCommand(Duration forkTimeout) {
    this.forkTimeout = forkTimeout;
  }

  /**
   * Runs the test verb's core.
   *
   * @return the exit status: {@link ExitCode#OK}'s value when every suite ran green; a failure
   *         is a {@link RuntimeException} for the one CLI boundary handler to report
   */
  @Override
  public Integer call() {
    var root = Objects.requireNonNull(this.projectRoot, "projectRoot");
    new TestVerb(root, JigTool.locate(), this.forkTimeout).execute();
    return ExitCode.OK.value();
  }
}
