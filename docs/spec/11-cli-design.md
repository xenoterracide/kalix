# CLI Design

<!--
SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

> **Status:** 🚧 Draft

## The binary is `run`

The command-line tool is `run` — Jenesis names its entry `Make`;
[the layer design](../superpowers/specs/2026-12-02-kalyx-layer-on-jig-design.md) took the
precedent and the npm shape. One binary, verbs as its first word. What survives
from the old surface is the discipline: atomic verbs, no task chaining,
reserved names that error. The `klx` binary, its wrapper, and its plugin verbs
are gone (see [What is gone](#what-is-gone)).

## The parser is picocli

The rim is [picocli](https://picocli.info) — `info.picocli`, a compile
dependency of the cli module alone; the lock module never sees it. Each verb
is two types: a `@Command` adapter whose `@Parameters` field the parser
injects — the one mutable field the codebase tolerates — and an immutable
core that takes its inputs by constructor and imports no picocli. `Main`
builds the `CommandLine` and installs one handler: a verb's failure is one
printed `kalyx: ` line, exit 1, and a grammar violation is picocli's own
usage, exit 2. The grammar is unchanged: `run <lock|build|test> <project-root>`,
no options, no `--help`, no `--version`. The exit codes stay 0, 1, and 2,
with 3 reserved.

## Diagnostics are log4j2, behind the boundary

The engine logs through [log4j2](https://logging.apache.org/log4j/2.x/):
the api in both modules, the backend in the cli jar. Seam logs are DEBUG
and INFO; the shipped `log4j2.xml` holds root at ERROR, so a plain run
prints nothing beyond the boundary's one line. The knob is a log4j2
configuration file — on the classpath or through
`-Dlog4j2.configurationFile` — never a CLI flag.

## No task chaining

Every invocation is one verb: the first word names the verb, the second is the
project root, and the shipped grammar has no options. Sequences are shell
sequences.

```bash
run lock && run build
```

There is no `clean` verb. Build outputs live in `out/`, a plain directory;
ephemeral CI starts fresh and needs no clean step.

## The verbs that ship

```
Missing required subcommand
Usage: run [COMMAND]
Commands:
  lock   generate the project's kalyx.lock from its BOM
  build  verify the lock and compile every module into out/
  test   run each module's whitebox suite in a forked JVM
```

The block above is what the binary prints for a bare `run`, byte for byte:
picocli's own usage, on standard error, exit 2. A verb missing its root
prints `Missing required parameter: '<project-root>'` and the verb's own
usage block.

| Verb        | Purpose                                                          |
| ----------- | ---------------------------------------------------------------- |
| `run lock`  | generate `kalyx.lock` from the BOM and the workspace descriptors |
| `run build` | verify the lock, then compile every module into `out/`           |
| `run test`  | run each module's whitebox suite in a forked JVM                 |

Every verb walks the whole workspace under `src/`; there is no per-module
selection. Everything a verb prints goes to standard error; the process is
silent on success. Failure is one line naming the failure: a digest mismatch
names the artifact, and a missing or malformed lock names `run lock` as the
remediation.

### Exit codes

| Code | Meaning  |
| ---- | -------- |
| `0`  | ok       |
| `1`  | error    |
| `2`  | usage    |
| `3`  | reserved |

### `run lock`

Reads the BOM at `<project-root>/.config/klx/pom.xml` and the workspace
descriptors under `src/<module>/main/java`, and writes
`<project-root>/kalyx.lock`: scope, module, GAV, version, sha256, `keyId`
(empty when unsigned), advisory state. Coordinates flow one way — `jig` maps
each BOM GAV to its module, the `requires` in the workspace descriptors are
matched against module names read from the BOM jars' own descriptors, and each
closure jar's true GAV comes from the `<origin>` purl of its cache POM. A
descriptor requiring a module with no BOM constraint fails the verb naming the
module; JDK system modules are exempt — the lock pins externals only.

Note: the design record's update-time sketch runs the lookup backwards as
written; the spike proved the direction above, and this spec keeps the proven
one.

### `run build`

Zero-trust. Before anything compiles, every pinned file in `jig`'s cache is
re-digested against its pin; a mismatch fails the verb naming the artifact,
and the remediation it names is `run lock`. `Resolver` resolves only the pins
into a `Resolution`, whose argfile carries the closure's module path and root
modules; no version selection remains. Each module
compiles by direct source listing into `out/<module>/classes`; production args
never carry `--patch-module` or `--add-reads`, which are the test seam's
tools.

### `run test`

The suite patch-compiles in-process — same package, package-private access,
the real module graph around it — then JUnit's console launcher forks in its
own JVM with `--patch-module`, `--add-reads`, and `--add-opens`. The
production descriptor never mentions a test framework; the fork's command
carries no engine code, so untrusted suite code is structurally isolated. The
suite runs against built classes: a module with none fails the verb, and the
fix it names is `run build`.

### Suites

`test` is the shipped suite. `testIntegration`, `testFixtures`, and user-named
suites repeat the same recipe — a patch set, a reads set, a tool module —
under Gradle-style camelCase names; the names are conventions, not keywords.
Those suites are later plans, not shipped surface. The suite's tool module is
a pin from the lock: the engine names `org.junit.platform.console`, and the
BOM and lock choose its version.

## Planned — not yet shipped

### Scripts run bare

The npm shape:

```bash
run lint                                    # a script executes bare
run                                         # bare run executes the entry point from config
run com.pinterest.ktlint:ktlint-cli:1.2.0   # an ad-hoc GAV rides the same form
```

A bare argument that parses as a coordinate is an ad-hoc GAV invocation —
coordinates are unmistakable syntax, so they cannot collide with script names.
Today the shipped dispatch prints usage for a bare invocation or any unknown
first word (exit 2); the forms above are direction, not present behavior.

### Reserved words still error

Script names cannot shadow verbs. Config naming a script `lock`, `build`, or
`test` fails loudly naming the reserved word — explicit error over silent
surprising behavior.

### The rest of the planned surface

- `run fetch` — primes the resolution cache for offline builds; v0 integration tests resolve online.
- `run lock --check` — stale locks fail CI, part of the Renovate–CI loop.
- The launcher shim and the `packageManager` pin — Node-style engine pinning,
  no per-repo wrapper files.
- Containers, advisories on OSV, PGP enforcement — later plans.

## What is gone

The `klx` surface is superseded in full: `exec` and `tool` collapse into
ad-hoc GAVs riding the `run` form, the `./klx` wrapper becomes the launcher
shim, and plugin verbs are not commands — tools run as ordinary tools with
their own BOMs, no first-party special case.
