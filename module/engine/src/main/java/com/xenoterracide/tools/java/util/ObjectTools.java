// SPDX-FileCopyrightText: Copyright © 2024, 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

/*
 * Copied from xenoterracide/java-commons@69a4933 (module/tools); delete this copy when the
 * artifact dependency lands. Trimmed to the message-bearing guard kalyx calls — the other
 * overloads have no call site here.
 */

package com.xenoterracide.tools.java.util;

import org.jspecify.annotations.Nullable;

/**
 * Utility methods for working with objects.
 */
public final class ObjectTools {

  private ObjectTools() {}

  /**
   * Returns the given object if it is not null. Otherwise, throws an {@link IllegalStateException}.
   *
   * @param <T>     the type of the object
   * @param o       the object
   * @param message the message to include in the exception
   * @return the object
   * @throws IllegalStateException if the object is null
   */
  public static <T> T illegalStateNull(@Nullable T o, String message) {
    if (o == null) {
      throw new IllegalStateException(message);
    }
    return o;
  }
}
