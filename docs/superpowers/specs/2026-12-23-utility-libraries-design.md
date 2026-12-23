<!--
SPDX-FileCopyrightText: 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Utility libraries

Authoring date: 2026-12-23.

## Decision

No general-purpose utility library. No Guava, no Apache Commons. The JDK
covers the idioms kalyx writes. Shared utilities migrate to the
java-commons artifact when it publishes; `ObjectTools` carries the copy
note. Libraries serve domains the JDK cannot: picocli (CLI), log4j
(logging), maven-model and plexus-xml (POM parsing), jig (resolution).

## Why

- Kalyx resolves and hashes its own module path. Guava and Commons are
  automatic modules: no `module-info`. They would sit second-class on
  the path the tool polices.
- The hand-written surface is small: one recursive delete, one
  descriptor regex scan, one null guard. No common library parses
  `module-info.java` source.
- The JDK grew the old Guava staples: `Objects.requireNonNull`,
  `List.copyOf`, `String.isBlank`.

## Consequences

- `engine.internal.FileTools` owns the walk-and-delete idiom. No second
  private copy.
- The lock file's JSON is the next real choice: a strict hand-rolled
  writer and reader, or a library. The lock phase's design decides.
