// SPDX-FileCopyrightText: 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.engine.jig;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The argfile jig writes for a resolve: the closure's module path and root modules.
 *
 * @param modulePath the jars of the resolved closure
 * @param addModules the closure's root modules
 * @param argfile the argfile to delete on close, or null for an empty resolution
 */
public record Resolution(
  List<Path> modulePath,
  List<String> addModules,
  @Nullable Path argfile
) implements AutoCloseable {
  private static final Pattern PATH_SEPARATOR = Pattern.compile(Pattern.quote(File.pathSeparator));

  private static final Pattern MODULE_SEPARATOR = Pattern.compile(",");

  private static final Pattern ESCAPE_SEQUENCE = Pattern.compile("\\\\([\\\\\"nrtf])");

  /**
   * Stores unmodifiable copies of the components.
   *
   * @param modulePath the jars of the resolved closure
   * @param addModules the closure's root modules
   * @param argfile the argfile to delete on close, or null for an empty resolution
   */
  public Resolution(List<Path> modulePath, List<String> addModules, @Nullable Path argfile) {
    Objects.requireNonNull(modulePath, "modulePath");
    Objects.requireNonNull(addModules, "addModules");
    this.modulePath = List.copyOf(modulePath);
    this.addModules = List.copyOf(addModules);
    this.argfile = argfile;
  }

  /**
   * The resolution of an empty pin set.
   *
   * @return an empty resolution with no argfile
   */
  public static Resolution empty() {
    return new Resolution(List.of(), List.of(), null);
  }

  /**
   * Joins a resolution jig produced with one the running image already loaded: the image entries
   * come last, and the external resolution keeps its argfile.
   *
   * @param external the resolution jig produced
   * @param image the image-loaded modules, which carry no argfile
   * @return the joined resolution
   */
  public static Resolution merge(Resolution external, Resolution image) {
    return new Resolution(
      Stream.concat(external.modulePath.stream(), image.modulePath.stream()).toList(),
      Stream.concat(external.addModules.stream(), image.addModules.stream()).toList(),
      external.argfile
    );
  }

  /**
   * Parses the argfile jig resolved: a {@code --module-path} value line and an
   * {@code --add-modules} value line, each decoded from jig's Java argument-file quoting.
   *
   * @param file the argfile jig wrote
   * @return the resolved module path, root modules, and argfile
   * @throws IllegalStateException when the argfile lacks an option or its value
   * @throws UncheckedIOException when the argfile cannot be read
   */
  static Resolution parse(Path file) {
    Objects.requireNonNull(file, "file");
    try {
      var lines = Files.readAllLines(file);
      var modules = value(lines, "--add-modules", file);
      return new Resolution(
        paths(value(lines, "--module-path", file)),
        List.of(MODULE_SEPARATOR.split(modules, -1)),
        file
      );
    } catch (IOException e) {
      throw new UncheckedIOException("could not read the argfile " + file, e);
    }
  }

  private static String value(List<String> lines, String option, Path file) {
    var index = lines.indexOf(option);
    if (index < 0 || index + 1 >= lines.size()) {
      throw new IllegalStateException("argfile " + file + " lacks " + option + " or its value");
    }
    return decode(lines.get(index + 1));
  }

  // jig quotes an argument that holds whitespace, a backslash, a quote, an apostrophe, or a hash,
  // escaping backslashes, quotes, and control characters; a cache path with spaces therefore
  // arrives quoted and must be decoded before it can become a path
  private static String decode(String line) {
    if (line.length() < 2 || line.charAt(0) != '"' || line.charAt(line.length() - 1) != '"') {
      return line;
    }
    return ESCAPE_SEQUENCE.matcher(line.substring(1, line.length() - 1)).replaceAll(escape ->
      Matcher.quoteReplacement(unescaped(escape))
    );
  }

  // \\ and \" keep the escaped character: the backslash only marks the escape
  private static String unescaped(MatchResult escape) {
    return switch (escape.group(1).charAt(0)) {
      case 'n' -> "\n";
      case 'r' -> "\r";
      case 't' -> "\t";
      case 'f' -> "\f";
      default -> escape.group(1);
    };
  }

  private static List<Path> paths(String joined) {
    var entries = new ArrayList<Path>();
    for (var entry : PATH_SEPARATOR.split(joined, -1)) {
      entries.add(Path.of(entry));
    }
    return List.copyOf(entries);
  }

  /**
   * Whether this resolution has no argfile.
   *
   * @return true for the empty resolution
   */
  public boolean isEmpty() {
    return this.argfile == null;
  }

  /**
   * The argfile option for another tool, absent for an empty resolution.
   *
   * @return the external tool arguments
   */
  public List<String> externalArgs() {
    var file = this.argfile;
    return file == null ? List.of() : List.of("@" + file);
  }

  /**
   * Joins the resolved module path with additional entries, which come last.
   *
   * @param extra the entries to append
   * @return the joined module path
   */
  public String joinedModulePath(List<Path> extra) {
    return Stream.concat(this.modulePath.stream(), extra.stream())
      .map(Path::toString)
      .collect(Collectors.joining(File.pathSeparator));
  }

  /**
   * Deletes the argfile; an empty resolution has nothing to delete.
   *
   * @throws UncheckedIOException when the argfile cannot be deleted
   */
  @Override
  public void close() {
    var file = this.argfile;
    if (file != null) {
      try {
        Files.delete(file);
      } catch (IOException e) {
        throw new UncheckedIOException("could not delete the argfile " + file, e);
      }
    }
  }
}
