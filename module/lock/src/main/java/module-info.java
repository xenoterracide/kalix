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
  requires org.apache.logging.log4j;
  requires org.apache.maven.v3.model;
  requires org.codehaus.plexus.util.xml;

  // the copied java-commons utilities are exported alongside the engine's own package so
  // the cli module reads the same copy; delete the copies when the published artifact lands
  exports com.xenoterracide.kalyx.lock;
  exports com.xenoterracide.tools.java.util;

  uses java.util.spi.ToolProvider;
}
