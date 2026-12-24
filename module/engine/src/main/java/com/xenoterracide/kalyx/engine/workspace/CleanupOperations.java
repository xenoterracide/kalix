// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.io.IOException;
import java.nio.file.Path;

/** Best-effort deletion of a workspace tree the engine no longer needs. */
interface CleanupOperations {
  /**
   * Deletes a directory and everything under it, children first.
   *
   * @param root the directory tree to delete
   * @throws IOException when the walk or any delete fails
   */
  void deleteRecursively(Path root) throws IOException;
}
