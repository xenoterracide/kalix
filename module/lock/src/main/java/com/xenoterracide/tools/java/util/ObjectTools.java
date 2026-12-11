// SPDX-FileCopyrightText: Copyright © 2024, 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

/*
 * Copied from xenoterracide/java-commons@69a4933 (module/tools); delete this copy when the
 * artifact dependency lands. Trimmed to the two message-bearing guards kalyx calls — the
 * message-less overloads have no call site here. One upstream typo fixed in passing:
 * illegalArgumentNull's @throws now names IllegalArgumentException, the type it throws.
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

  /**
   * Returns the given object if it is not null. Otherwise, throws an {@link IllegalArgumentException}.
   *
   * @param <T>     the type of the object
   * @param o       the object
   * @param message the message to include in the exception
   * @return the object
   * @throws IllegalArgumentException if the object is null
   */
  public static <T> T illegalArgumentNull(@Nullable T o, String message) {
    if (o == null) {
      throw new IllegalArgumentException(message);
    }
    return o;
  }
}
