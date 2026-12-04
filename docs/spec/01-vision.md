# Kalyx Vision & Philosophy

<!--
SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
SPDX-FileCopyrightText: 2026 Kalyx Contributors

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

> **Status:** 🚧 Draft

## What is Kalyx?

Kalyx is the layer above Netflix's `jig`, not a fifth build engine. The
binding record of that restart — intent, rejected approaches, user decisions,
and the phasing under which the rest of this corpus shrinks — is
[the layer design](../superpowers/specs/2026-12-02-kalyx-layer-on-jig-design.md).

`jig` owns what JPMS tooling now ships, driven from `module-info.java`:

- resolution against Maven repositories
- compilation
- assembly: jars, JMODs, runtime images
- publishing, riding `jig`'s Maven commands

Kalyx owns what no JPMS tool ships:

- the test suite lifecycle, whitebox first, through `--patch-module`
- the immutable lock and its supply chain
- the BOM policy — version constraints in the one file format Renovate
  already pushes

Every seam between the layers is a Java argfile. If `jig` churns or dies, a
replacement resolver does not touch suites, lock, or config.

## Division of truth

| File                  | Owns                                          |
| --------------------- | --------------------------------------------- |
| `module-info.java`    | the graph: requires, exports, opens, provides |
| `.config/klx/pom.xml` | version constraints (`dependencyManagement`)  |
| `kalyx.lock`          | exact pins, hashes, advisory state            |

No versions live in `module-info.java` comments, and no bespoke YAML holds
them: the BOM is a `pom.xml` because that is the file Renovate already
pushes. `kalyx.lock` is immutable, committed, and the only input builds read:
a build may download pinned bytes, but it never selects versions — nothing is
left to select.

## What ships

The engine is the `run` binary with three verbs ([spec 11](11-cli-design.md));
exit codes are fixed: 0 ok, 1 error, 2 usage, 3 reserved.

- `run lock` reads the workspace descriptors and the BOM, maps each pinned GAV
  to its module, walks the real compile-time closure through `jig`, and writes
  `kalyx.lock`: scope, module, GAV, version, sha256, `keyId` (empty when
  unsigned), advisory state. Each closure jar's true coordinates come from its
  cache `<origin>` purl. A descriptor requiring a module the BOM does not
  cover fails the verb naming the module; JDK system modules are exempt — the
  lock pins externals only.
- `run build` is zero-trust: it re-digests every pinned file before anything
  runs — a mismatch fails the verb naming the artifact — resolves argfiles
  from pins only, and compiles each module by direct source listing into
  `out/<module>/classes`.
- `run test` patch-compiles the whitebox suite in-process, then forks JUnit's
  console launcher in its own JVM with `--patch-module`, `--add-reads`, and
  `--add-opens`. The production descriptor never mentions a test framework,
  and the fork's command carries no engine code.

`jig` is a compile-time dependency of the engine: the engine requires the
tool module and locates its ToolProvider through the standard ServiceLoader
in its own layer. Its exported API covers no engine seam — the resolve, the
GAV lookup, and the origin cache read stay on the provider's command
surface.

## What survives

- **JPMS-native.** The module graph is the project; tests run on the module
  path, never the class path.
- **Secure by default.** Every pin carries a sha256, and every build
  re-digests before anything compiles.
- **Reproducible.** Builds resolve nothing, so they cannot resolve
  differently: same commit, same lock, same bits.
- **Whitebox first.** Same-package tests against package-private code, on the
  real module graph.

## Later plans — never read as present

`run fetch` (primes the resolution cache for offline builds), `run lock --check` with the
Renovate–CI loop, blackbox and integration suites, the launcher shim and the
`packageManager` pin, containers, advisories on OSV, PGP enforcement,
self-hosting. Each lands with its phase; until then no spec may state it as
shipped.

## License

See project root for licensing details.
