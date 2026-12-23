// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

import org.jspecify.annotations.NullMarked;

/**
 * Kalyx engine module: build and resolution behavior.
 */
@NullMarked module com.xenoterracide.kalyx.engine {
  requires static org.jspecify;
  requires com.netflix.tools.jig;
  requires org.apache.logging.log4j;
  requires org.apache.maven.v3.model;
  requires org.codehaus.plexus.util.xml;

  exports com.xenoterracide.kalyx.engine.lock;
  exports com.xenoterracide.kalyx.engine.jig;
  exports com.xenoterracide.kalyx.engine.workspace;
  exports com.xenoterracide.tools.java.util;

  uses java.util.spi.ToolProvider;
}
