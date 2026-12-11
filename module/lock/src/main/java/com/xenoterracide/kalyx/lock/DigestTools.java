// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.lock;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The engine's file digest: streams the bytes through the hash, never loading a file into heap.
 */
public final class DigestTools {

  private static final Logger LOG = LogManager.getLogger();

  private DigestTools() {}

  /**
   * Digests a file to lowercase hex.
   *
   * @param file the file to digest
   * @return the file's SHA-256, 64 lowercase hex characters
   * @throws UncheckedIOException when the file cannot be read
   */
  public static String sha256(Path file) {
    var digest = newDigest();
    try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
      input.transferTo(OutputStream.nullOutputStream());
    } catch (IOException e) {
      throw new UncheckedIOException("could not digest " + file, e);
    }
    var sha256 = HexFormat.of().formatHex(digest.digest());
    LOG.debug("sha256 {} of {}", sha256, file);
    return sha256;
  }

  private static MessageDigest newDigest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("no SHA-256 on this JVM", e);
    }
  }
}
