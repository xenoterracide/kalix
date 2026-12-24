// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import picocli.CommandLine;

/**
 * The run binary's entry point: the picocli wiring over the verb adapters, in-JVM testable.
 */
public final class Main {

  private static final Logger LOG = LogManager.getLogger(Main.class);

  private Main() {}

  /**
   * Parses and runs the invocation: the standard help and version options print to standard
   * output, a verb's diagnostics go to standard error, and the process stays silent on success.
   *
   * @param args the invocation: a verb with the project root, the standard help and version
   *     options, or anything else is usage
   * @return the exit status the process should exit with
   */
  public static int execute(String... args) {
    return execute(CommandLine.defaultFactory(), args);
  }

  /**
   * The integration seam: the factory that builds the verb instances the parser dispatches, so
   * a pre-built verb can ride the full boundary.
   *
   * @param factory the creator of the verb instances picocli dispatches
   * @param args the invocation: exactly a verb and the project root — anything else is usage
   * @return the exit status the process should exit with
   */
  static int execute(CommandLine.IFactory factory, String... args) {
    var cli = new CommandLine(new RunCommand(), factory);
    cli.setExecutionExceptionHandler(Main::reportFailure);
    return cli.execute(args);
  }

  /**
   * The one CLI boundary: a verb's failure is one printed line, and the usage errors stay
   * picocli's own.
   *
   * @param failure the failure a verb threw
   * @param command the failing command
   * @param parse the parse that dispatched it
   * @return the exit status after the printed line: {@link ExitCode#ERROR}'s value
   * @throws IllegalStateException when the parser hands the boundary a failure no verb
   *         declares: no verb throws a checked failure
   */
  private static int reportFailure(Exception failure, CommandLine command, CommandLine.ParseResult parse) {
    if (failure instanceof RuntimeException runtime) {
      // the troubleshooter's full stack behind the config knob; the user's one line prints below
      LOG.debug("a verb failed", runtime);
      return ErrorTools.report(runtime);
    }
    // anything but a runtime failure is the parser's own malfunction: crash loudly
    throw new IllegalStateException(failure);
  }

  // CHECKSTYLE.OFF: UncommentedMain
  // this main is the real entry point, not a debugging leftover — the check exists for those
  /**
   * The process entry point: exits with {@link #execute(String...)}'s status.
   *
   * @param args the command line
   */
  public static void main(String[] args) {
    System.exit(execute(args));
  }

  // CHECKSTYLE.ON: UncommentedMain
}
