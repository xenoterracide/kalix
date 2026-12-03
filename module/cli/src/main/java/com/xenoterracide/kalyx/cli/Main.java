// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

/**
 * The run binary's entry point: a dispatch table over the verbs, in-JVM testable.
 */
public final class Main {

  private static final String USAGE = "usage: run <lock|build|test> <project-root>";

  private Main() {}

  /**
   * Dispatches the verb named by the first argument, and everything a verb prints goes to standard
   * error: the process stays silent on success.
   *
   * @param args the invocation: the verb, then the verb's own arguments
   * @return the exit status the process should exit with
   */
  public static int run(String[] args) {
    if (args.length == 0) {
      return usage();
    }
    return switch (args[0]) {
      case "lock" -> args.length < 2 ? usage() : LockCommand.run(args);
      case "build" -> args.length < 2 ? usage() : BuildCommand.run(args);
      case "test" -> notImplemented(args[0]);
      default -> usage();
    };
  }

  // CHECKSTYLE.OFF: UncommentedMain
  // this main is the real entry point, not a debugging leftover — the check exists for those
  /**
   * The process entry point: exits with {@link #run(String[])}'s status.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    System.exit(run(args));
  }

  // CHECKSTYLE.ON: UncommentedMain

  private static int usage() {
    System.err.println(USAGE);
    return ExitCode.USAGE.value();
  }

  private static int notImplemented(String verb) {
    System.err.println(verb + ": not implemented");
    return ExitCode.NOT_IMPLEMENTED.value();
  }
}
