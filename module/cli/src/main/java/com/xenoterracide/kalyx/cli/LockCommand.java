// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import com.xenoterracide.kalyx.lock.JigTool;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/**
 * The lock verb's CLI adapter: the rim that hands the parser's project root to the lock core.
 *
 * <p>The parser injects the annotated field after construction — the mutable-field idiom
 * picocli requires, tolerated here and nowhere else; the core sees only its immutable
 * input.</p>
 */
@Command(name = "lock", description = "generate the project's kalyx.lock from its BOM")
final class LockCommand implements Callable<Integer> {

  // null until the parse fills it: the parser's injection target, never read by the core
  @Parameters(index = "0", paramLabel = "<project-root>")
  private @Nullable Path projectRoot;

  /**
   * Runs the lock verb's core.
   *
   * @return the exit status: {@link ExitCode#OK}'s value when the lock was written; a failure
   *         is a {@link RuntimeException} for the one CLI boundary handler to report
   */
  @Override
  public Integer call() {
    var root = Objects.requireNonNull(this.projectRoot, "projectRoot");
    new LockVerb(root, JigTool.locate()).execute();
    return ExitCode.OK.value();
  }
}
