// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

import org.jspecify.annotations.NullMarked;

/**
 * Kalyx CLI module: the run binary.
 */
@NullMarked module com.xenoterracide.kalyx.cli {
  requires static org.jspecify;
  requires com.xenoterracide.kalyx.engine;
  requires info.picocli;
  requires org.apache.logging.log4j;
  requires org.apache.logging.log4j.core;

  // picocli injects the verb adapters' parser-annotated fields reflectively: the rim package
  // opens to the parser and to nothing else
  opens com.xenoterracide.kalyx.cli to info.picocli;
}
