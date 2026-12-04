// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

/**
 * Kalyx lock module.
 */
module com.xenoterracide.kalyx.lock {
  requires static org.jspecify;
  requires com.fasterxml.jackson.databind;
  requires com.netflix.tools.jig;
  requires org.apache.maven.v3.model;
  requires org.codehaus.plexus.util.xml;

  exports com.xenoterracide.kalyx.lock;

  uses java.util.spi.ToolProvider;
}
