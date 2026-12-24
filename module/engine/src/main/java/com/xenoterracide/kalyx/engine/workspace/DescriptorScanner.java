// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Scans a module descriptor's source text: its declaration and its requires. */
final class DescriptorScanner {

  private static final Pattern MODULE_DECLARATION = Pattern.compile("\\b(?:open\\s+)?module\\s+([\\w.]+)");

  private static final Pattern REQUIRES_DIRECTIVE = Pattern.compile(
    "\\brequires\\s+(?:static\\s+|transitive\\s+)*([\\w.]+)\\s*;"
  );

  private static final Pattern NON_CODE = Pattern.compile(
    "//[^\n]*|(?s)/\\*.*?\\*/|\"\"\"(?s:(?:[^\\\\]|\\\\.)*?)\"\"\"|\"(?:[^\"\\\\\n]|\\\\.)*\""
  );

  private DescriptorScanner() {}

  static ModuleFacts scan(Path source) throws IOException {
    var text = stripCommentsAndLiterals(Files.readString(source));
    var declaration = MODULE_DECLARATION.matcher(text);
    if (!declaration.find()) {
      throw new IllegalStateException("no module declaration in " + source);
    }
    var requires = new LinkedHashSet<String>();
    var directive = REQUIRES_DIRECTIVE.matcher(text);
    while (directive.find()) {
      requires.add(directive.group(1));
    }
    return new ModuleFacts(declaration.group(1), List.copyOf(requires));
  }

  // literal contents are not declarations: an annotation value such as
  // @Deprecated(since = "module not.real") must never feed the scan
  private static String stripCommentsAndLiterals(String source) {
    var cleaned = new StringBuilder(source.length());
    var matcher = NON_CODE.matcher(source);
    while (matcher.find()) {
      matcher.appendReplacement(cleaned, " ");
    }
    matcher.appendTail(cleaned);
    return cleaned.toString();
  }
}
