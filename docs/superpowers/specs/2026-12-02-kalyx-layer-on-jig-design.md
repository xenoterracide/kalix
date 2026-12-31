<!--
SPDX-FileCopyrightText: 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Design: Kalyx as a layer on jig

Date: 2026-12-02. Status: awaiting approval.

## Intent

Kalyx restarts as the layer above Netflix's `jig`, not as a fifth build
engine. jig resolves, compiles, assembles, and publishes from
`module-info.java`. Kalyx owns what no JPMS tool ships: the test suite
lifecycle with whitebox first, the immutable lock and supply chain, and a
version source Renovate can keep pushing.

## Why now

JPMS was the goal. Netflix shipped `ja`/`jig` (preview, Apache-2.0,
JDK 25+); Rafael Winterhalter shipped Jenesis. Both treat
`module-info.java` as the project file, so the plumbing the spec assumed
Kalyx must build — module graphs, coordinate mapping, MR-JAR, Maven
bridging, publishing — now exists upstream.

None of them tests the way this project must:

- ja's unit-test path puts JUnit in the production descriptor:
  `ja require --static org.junit.jupiter` (Development wiki). The
  published `module-info` then declares the test stack, and test
  fixtures lose their own artifact — or the main descriptor takes a
  fixture cycle to keep them.
- Jenesis states the `--patch-module` idiom "is not supported" and takes
  whitebox tests apart into test modules.
- Maven 4's `module-info-patch.maven` dies at Surefire.
- Gradle defaults tests to the class path, which untests the module graph.

Whitebox is a must, and so is a clean production descriptor. That, plus
the lock, is the product.

## Goals

- Whitebox suites: same-package tests against package-private code, on
  the module path, via `--patch-module`.
- `module-info.java` is the only project descriptor. No versions in
  comments.
- Renovate stays the update engine. It bumps `.config/klx/` BOMs.
- Node-style tool pinning: config names the exact engine version; the
  `run` shim downloads those jars and runs them. No per-repo wrapper
  files.
- `kalyx.lock` is immutable, committed, and the only input builds read.
- Supply chain: hashes, PGP, advisories, malware block (specs 06, 08).
- Every seam is a Java argfile. No fork of jig's code. Kalyx calls jig
  in-process through its public ToolProvider.

## Non-goals

- No new resolver. jig resolves; Kalyx pins.
- No formatter, symbol search, or doc server. `jfmt`, `jist`, and
  `jdocserver` exist. They run as ordinary tools, with their own BOMs —
  no first-party special case.
- No Gradle-style source sets. A suite is a patch set and a reads set.
- No new repository protocol. Publishing rides jig's Maven commands.

## Anti-goals

- Versions in `module-info.java` comments as source of truth. ja's
  format becomes an export, if ever needed.
- Test dependencies in the production descriptor. `requires static`
  unit tests ship the test stack in the published graph. Rejected.
- Version selection at build time. Pinned downloads are the zero
  command; a build that picks versions is not reproducible.
- Tests on the class path. It hides the module graph.

## Approaches

1. Layer on jig. Picked. jig's contract is argfiles and ToolProvider;
   we compose. Kalyx keeps the risky, differentiated spec territory and
   drops solved plumbing.
2. Independent engine. Rejected. It rebuilds resolution and Maven
   bridging on a one-person budget. Spec 07 called
   module-info-as-declaration "the dream" and compromised to YAML; jig
   shipped the dream.
3. Fold into ja/jig or Jenesis. Rejected. Whitebox is a must and both
   refuse it — Jenesis by philosophy, ja by descriptor pollution. The
   lock and governance layers are non-goals upstream.

## Constraints

- jig is preview, one author, 0.x, JDK 25+ only. Pin it in the lock as
  a tool dependency; upgrades are lock diffs.
- The argfile seam is the isolation boundary. If jig churns or dies, a
  replacement resolver does not touch suites, lock, or config.
- JEP 261: `--patch-module` cannot replace `module-info.class`; a patch
  adds code only. `--add-reads` supplies the rest.
- Renovate reads `pom.xml` `dependencyManagement`; it does not read
  bespoke YAML. `fileMatch` reaches `.config/klx/*.pom.xml`.

## Design

Division of truth:

| File             | Owns                                           |
| ---------------- | ---------------------------------------------- |
| module-info.java | the graph: requires, exports, opens, provides  |
| pom.xml BOM      | version constraints, `dependencyManagement`    |
| kalyx.lock       | exact pins, hashes, signatures, advisory state |

Update time only:

1. Read `requires` from the descriptors.
2. Map module to GAV: `jig --lookup-module`.
3. Pick versions from the BOM constraints.
4. jig walks the transitive closure.
5. Pin the closure into `kalyx.lock`.

Build time reads the lock only:

```sh
jig --add-requires org.junit.platform.console@6.1.3 \
  --resolve-options module-path,add-modules --write-argfile main.args
```

A build may download pinned bytes — the zero command, spec 06
unchanged. It may not select versions; nothing is left to select.
`run fetch` primes jig's cache for offline work (UC-007), and v1 keeps
one artifact cache: jig's.

Kalyx calls jig in-process through its public ToolProvider — no
shelled-out subprocess, no JVM restart per step, the same arg contract.
The module layer serving the lookup keeps jig out of Kalyx's own
descriptor. Untrusted code stays in its own JVM: suites, and apps
through bare `run`.

Suites are one mechanism with per-suite patch and reads sets:

```sh
javac @main.args \
  --patch-module com.example.app=src/test/java \
  --add-reads com.example.app=org.junit.jupiter \
  -d out/test-classes

java @main.args \
  --patch-module com.example.app=out/classes:out/test-classes \
  --add-reads com.example.app=org.junit.jupiter \
  -m org.junit.platform.console
```

Test code lives inside the module under test for the task's duration.
Same package, package-private access, real module graph around it. The
production descriptor never mentions JUnit. Blackbox and integration
suites are the same recipe with the test module as its own root.

Fixtures stay separate without a shipped cycle: the fixture module
requires the module under test, and the test task adds the reverse read
(`--add-reads`) for its own duration. Published descriptors stay a DAG.

Renovate contract:

- Renovate bumps the BOM in a PR.
- CI regenerates the lock; the PR carries both diffs.
- Stale locks fail CI (`run lock --check`). Spec 06's detection moves
  to CI.

Supply chain: jig ships `module-info.hash`, a committed per-module
sha256 file with `--update-module-hashes` / `--verify-module-hashes`.
`kalyx.lock` extends that shape to the workspace: versions, hashes, PGP
key IDs, advisory state, malware block (specs 06, 08). Jenesis already
pins the whole closure — every jar and every POM hashed, strict mode,
OpenPGP signatures with key-expiry rules — under Apache-2.0. Take its
semantics, not its format: its pin records live in module-info
comments, which the division of truth rejects. The license permits the
code; a second engine does not.

Enforcement runs where bytes first enter: lock regeneration in CI and
`run fetch`. Every build re-checks hashes through jig's verify flags.
Advisories read OSV at update time; the malware blocklist is repository
governance (spec 08) and ships after v1.

Launcher: `kalyx.yaml` pins the engine — `packageManager: klx@0.1.0` —
Node's model. A global `run` shim reads the pin, fetches the engine's
jars from Central, verifies them under the lock's rules, and delegates.
One mechanism pins every tool: the engine, jig, and ad-hoc artifacts.
The shim cannot pin itself; Jenesis's launcher floor — it refuses
engine versions known unsafe — is the steal for that.

CLI: the binary is `run`; Jenesis names its entry `Make`. Scripts run
bare, the npm shape — `run lint`. Bare `run` executes the entry point
from config, and an ad-hoc GAV rides the same form — `run
com.pinterest.ktlint:ktlint-cli:1.2.0` — coordinates are unmistakable
syntax. Reserved words still error (spec 11).

## User decisions

- Whitebox is a must. (2026-12-02)
- Test dependencies never enter the production descriptor; ja's
  `requires static` unit tests rejected. (2026-12-02)
- Versions come from a kept BOM, not module-info comments. (2026-12-02)
- The BOM is a `pom.xml` Renovate already pushes. (2026-12-02)
- The engine version is pinned in config; a shim fetches the right
  jars. (2026-12-02)
- The CLI binary is `run`, Jenesis's `Make` precedent; scripts execute
  bare. Hedged — retriable before first release. (2026-12-02)
- `module/config` and `elaboration-milestones.md` are deleted, not
  adapted; superseded code does not seed the restart. (2026-12-02)
- This repo stays Maven-built through construction; dogfooding — the
  migration to Kalyx-on-jig — is a Transition milestone. (2026-12-02)
- Tool BOMs live under `.config/klx/` with the product BOM — never the
  root. (2026-12-02)
- jig runs in-process through its ToolProvider, not as a subprocess.
  (2026-12-02)

## Calls

Correct any of these:

- BOM constraints are exact versions, not ranges. Ranges are Renovate's
  `rangeStrategy`, not a file format.
- The lock pins the whole closure, so conflict selection happens once,
  at update time. Builds never resolve.
- Test fixtures become modules (`com.example.app.fixtures`), not
  classifier jars. Consumers require the module.
- Entry points live in Kalyx config, not `@mainClass` Javadoc tags. The
  tags export, if interop ever matters.
- ja interop (comment versions, Javadoc tags) is an unbuilt export.
  Deferred until someone needs it.
- BOMs live under `.config/klx/`, each `packaging pom`,
  `dependencyManagement` only, repo-local in v1: `pom.xml` for the
  product and its suites, `<tool>.pom.xml` per tool —
  `checkstyle.pom.xml`. A tool resolves against its own BOM, in its own
  process, so tool constraints never fight product constraints. No
  `pom.xml` sits at the root; a Kalyx project is not a Maven project.
  During construction this repo's Maven parent plays the product BOM's
  role.
- Packaging splits: jig assembles jars, JMODs, and runtime images;
  Kalyx builds containers — spec 02's sweet spot. `run jar` and `run
assemble` ride jig.
- Phasing: the spike; suites and lock; the Renovate–CI loop; containers;
  advisories on OSV; self-hosting in Transition. Spec rewrites land with
  each phase, so the corpus never describes a dead design.
- Spec disposition: 01 rewrites around the layer split; 04, 06, 08, 09,
  13 survive; 02, 05 shrink to `src/<module>` layout conventions; 03,
  07, 14 shrink to policy, lock semantics, and scopes; 10, 11, 12
  narrow — jig owns resolution, compile, publish, and assembly; suites
  and containers stay ours; 11 rewrites around the `run` binary.
- 2026-12-24: the invented `src/<module>/main/java` layout is dead. A
  subproject is `<dir>/src/main/java`, flat at the root or one
  container level deep, and `.config/klx/pom.xml` may declare
  `<modules>` — root-relative paths — to override discovery. Spec 05's
  conventional examples stand; output keys are the subproject's
  root-relative path, so nested subprojects cannot collide.
- 2026-12-24: a BOM entry may carry its JPMS module name in
  `<classifier>`; a declared name skips jig's lookup. Resolution is
  image-first: a pin the running layer already loads resolves from that
  layer's jar location, and a declared external jig cannot locate
  resolves through a relocation POM seeded into jig's location cache
  before `--add-requires`. Spec 07's "Current BOM semantics" carries the
  details.

## Left to the builder

- Spike, throwaway: prove the recipe on a two-module project —
  lock-fed `--add-requires`, whitebox patch compile, console launcher
  run.
- Lock format v1: JSON; scope, module, GAV, version, sha256, key ID,
  advisory state. Closures pin per scope — one GAV can pin differently
  for a tool and the product.
- Suite schema: name, patch set, reads set, tool module.
- CI wiring: lock regeneration on Renovate PRs; `run lock --check`.
- Renovate `fileMatch` and `packageRules` for the BOMs.
