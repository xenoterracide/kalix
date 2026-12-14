<!--
SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Design: the engine as domain objects

Date: 2026-12-14. Status: approved 2026-12-14.

## Intent

Rebuild the suites-and-lock engine's internals as domain objects.
`Workspace`, `WorkspaceModule`, and `Suite` own their behavior. The
verbs become thin scripts. No user-visible behavior changes.

## Why

The human's review of PR 204: the PR "mistook every single class as a
utility instead of designing in an object oriented way", breaking
coding-standards rule 1. The controller read all 28 main-source
classes. The evidence:

- `runJavac` exists three times (`DescriptorTools:246`, `BuildVerb:246`,
  `TestVerb:386`), identical but the failure-message prefix.
- The jig resolve exists twice (`ResolveTools.resolve`,
  `BuildVerb.resolve`): same flags, same argfile dance.
- The argfile is parsed twice into two types (`Argfile` in lock,
  `Resolution` in cli), with an identical "lacks option" guard.
- The workspace src scan exists twice (`BuildVerb.workspaceModules`,
  `TestVerb.workspaceModules`); `nameOf` and argfile delete twice.
- `ForkTools.complete` takes process, reader, output, failure, module:
  object state passed as parameters.
- `JigTool.locate()` is service-located inside behavior
  (`LockGenerator:60`, `BuildVerb:111`).
- `BuildVerb.compile` is static and takes `root` although `this.root`
  exists.

Statics hid the duplication: each call site shaped inputs its own way,
so no shared object could emerge.

## Goals

- One concept, one type, one home: resolution, workspace module, cache
  layout, javac, fork.
- Aggregates own their behavior; verbs are thin scripts.
- Constructor injection. Service location only at the composition root.
- Names name responsibilities. The `Tools` suffix survives only on true
  pure functions.

## Non-goals

- No new features, flags, verbs, or output.
- No DI framework, no new dependencies.
- No interface-per-class ceremony: an interface needs a real second
  implementation. `ToolProvider` is already the seam for `JigTool` and
  `Javac`.

## Anti-goals

- Changing any pinned message, the grammar, or the exit codes.
- Rewriting test assertions or weakening coverage.
- `null` sentinels where an empty value object works.

## Constraints (the pins)

- Grammar `run <lock|build|test> <project-root>` exactly; exits 0/1/2,
  3 reserved; usage output is picocli's; no new CLI flags.
- Every thrown message and the `kalyx: ` one-liner byte-identical.
- Whitebox suites; untrusted suite code stays forked; the fork command
  carries no engine code.
- log4j2 diagnostics are config-file controlled, quiet by default,
  DEBUG/INFO only.
- Production descriptors carry no test dependencies.
- Coverage: cli >=0.92 (contract; machine rule 0.90), lock >=0.90,
  clean single-run merged evidence per wave.
- Picocli rims keep the mutable-injection idiom; everything below them
  is immutable from construction.
- Dated records under `docs/superpowers/specs` are history; the living
  corpus under `docs/spec` follows shipped reality in the final wave.

## Approaches

- **Statics with `Tools` suffixes (status quo).** Declined by the
  human: services were mistaken for utilities.
- **A — domain objects, verbs keep their pipeline structure.**
  Considered and first picked, then superseded by the human: "I picked
  A, but I should have picked B, let's go with B."
- **B — full aggregate remodel (picked).** `Workspace` /
  `WorkspaceModule` / `Suite` own behavior end-to-end; verbs become
  thin scripts. The human accepts the larger blast radius and the
  test-seam churn.

## The model

All type names and placements below are controller calls unless the
human said otherwise. "Absorbs" lists the code the type replaces; the
absorbed class is deleted by the end of its wave. Plan-writing
clarifications, approved with this doc: verbs take `JigTool` in their
constructors from wave 2; `builtFacts` lives on `Workspace`; the test
verb keeps a scan-only mode.

### lock module (`com.xenoterracide.kalyx.lock`, already exported)

- **`Javac`** — the one javac gateway, mirroring `JigTool`: wraps the
  `javac` `ToolProvider`, runs args, logs the command and duration at
  DEBUG. Absorbs the three `runJavac` copies. The failure label is a
  parameter: the messages "descriptor compile failed", "build compile
  failed", "suite compile failed" (each `" (exit N):\n" + out + err`)
  and "no javac ToolProvider on this JVM" stay byte-identical.
- **`Resolver`** — constructor-injected `JigTool`; resolves pins into a
  `Resolution`. Absorbs `ResolveTools` and `BuildVerb.resolve`, ending
  the cross-verb static call. Keeps both contexts byte-identical:
  "could not resolve the BOM closure" (lock generation) vs "could not
  resolve the lock's closure" (build/test), the shared "jig resolve
  failed (exit N):\n" + out + err, and the two temp prefixes
  `kalyx-resolve-` / `kalyx-build-`.
- **`Resolution`** — the single argfile concept, absorbing `Argfile`
  and cli's `Resolution`. Carries the argfile `Path`, the module path
  as `List<Path>`, the root modules as `List<String>`, and is
  `AutoCloseable`: `close()` deletes the argfile ("could not delete the
  argfile " + file preserved), so `try (var r = resolver.resolve(...))`
  replaces the manual finally-deletes. `Resolution.empty()` replaces
  every `null` argfile/resolution sentinel; callers stop branching on
  empty — the resolver returns the empty value when there are no pins.
  Exposes the joined-string shapes the flags need (module path joined
  with extra entries appended; root modules joined) so no call site
  re-joins by hand. Owns `jarFor(module, version)` ("jig's cache
  provided no jar for module M @V"). Parse messages ("argfile F lacks
  OPT or its value", "could not read the argfile F") byte-identical.
- **`JigCache`** — everything known about jig's on-disk cache:
  `atUserDefault()` (XDG/user.home rules, "no user.home property"),
  `artifactFile(pin)` (the two-segment namespace layout), static
  jar-level functions `cachedGav(jar)` (the `<origin>` purl read and
  all its messages) and `jarModuleName(jar)` ("could not read the
  module name of " + jar). Absorbs `VerifyTools`' cache knowledge and
  `LockGenerator.cachedGav` and `DescriptorTools.jarModuleName`.
- **`Bom`** — a parsed BOM: the constraints, the module pins via
  `JigTool` ("jig could not map G:A:V to a module", "the BOM maps two
  entries to module M"), the coverage check ("module R is required by M
  but has no BOM constraint", the BOM/JDK/workspace exemption).
  Absorbs `BomTools` and `LockGenerator`'s BOM statics, including
  `checkBomCoverage`; "two BOM entries provide module M" and the
  managed-entry parse messages stay byte-identical.
- **`Workspace`** — the project root's layout and module set:
  `src/<dir>/main/java` scanning (both "no src directory" / "no
  module-info.java" variants per verb context), `out/<dir>/classes` and
  `out/<dir>/test-classes` paths, the descriptor compile through
  `Javac` with unobservable-requires stubs, the topological compile
  order with the cycle guard ("requires cycle in the workspace: "
  chain), the sibling-output computation, `compileAll(resolution)`
  accumulating compiled siblings, and `builtFacts(dir)` (the built
  `module-info.class` read; "no built classes at F: run build before
  test"). A scan-only mode serves the test verb: today's `test` lists
  directories without compiling descriptors, and that must not change.
  Absorbs `DescriptorTools`, `BuildVerb.workspaceModules`/`readModule`,
  `TestVerb.workspaceModules`/`siblingClasses`/`facts`, and
  `CompileOrder`'s sorting.
- **`WorkspaceModule`** — one described workspace module: directory
  name, source root, descriptor facts (the scan-only test path carries
  no facts). Absorbs `DescriptorTools.WorkspaceDescriptor`,
  `BuildVerb.WorkspaceModule`, and the duplicated `nameOf`.
- **`LockGenerator`** — stays the public generation entry, now
  constructor-injected with `JigTool` and orchestrating `Bom`,
  `Resolver`, `JigCache`, `Workspace`. The closure's true-GAV mapping
  (jar descriptor first, jig lookup fallback: "no module name for G:A:V
  (jar J)") and pin assembly (`DigestTools.sha256`, product scope,
  advisory OK, unsigned) live here.
- **Unchanged:** `JigTool`, `KalyxLock`, `LockedArtifact`,
  `BomConstraint`, `ModuleFacts`, `AdvisoryState`, `DigestTools`,
  `ObjectTools` (genuine pure utilities).

### cli module (`com.xenoterracide.kalyx.cli`)

- **`Suite`** — an aggregate, no longer a bare record: the definition
  (name, patch set, reads, tool module; `defaultFor(dir, facts, lock)`
  stays the derivation and gains the directory-must-match-module
  validation: "src/D declares module M: its suite lives at
  src/<module>/test/java, so the directory must be named after the
  module") bound to its workspace. `run(workspace, dir, resolution,
siblings, forkTimeout)` owns the empty-suite skip, the no-framework
  failure ("the lock pins no artifacts: no test framework for D's
  suite"), the patch compile via `Javac` (`--patch-module`, conditional
  `--add-reads`, the "empty reads would emit a malformed flag" guard),
  and the fork. Absorbs `TestVerb`'s `runSuite`/`patchCompile`/
  `modulePath`/`testPackages`/`requireModuleNameMatchesDirectory`; the
  `SuiteRun` record folds into it.
- **`Fork`** — one suite's forked JVM as an object: constructor takes
  command, module, timeout; `run()` owns the process, the concurrent
  drain, the bounded wait, the kill, the bounded join, the best-effort
  close. Absorbs `ForkTools`; every timeout/drain/exit message
  byte-identical, including "the suite of M did not exit within T" and
  the lingering-descendant line.
- **`LockVerifier`** — the build/test zero-trust gate:
  `readLock(path)` + `MissingLockException` ("kalyx.lock missing or
  unreadable; run lock") and `verify(lock)` re-digesting pins through
  `JigCache` ("sha256 mismatch for G:A:V: pinned P, actual A").
  Absorbs `VerifyTools`.
- **Verbs** — `LockVerb`/`BuildVerb`/`TestVerb` keep immutable
  constructors, now with `JigTool` injected (including the
  `forkTimeout` seam and its pinned validation) and `execute()`.
  Bodies become thin scripts: locate nothing, hold no private static
  webs, pass no `root` between statics.
- **Rims** — `LockCommand`/`BuildCommand`/`TestCommand` are the
  composition root: the only `JigTool.locate()` call sites, injecting
  the located tool into the verbs. `TestCommand(Duration)` and the
  `Main.execute(factory)` seams stay. `Main`, `RunCommand`, `ExitCode`,
  `ErrorTools` unchanged.

## Test migration

Assertions and expected messages never change. Mechanical re-pointing,
renaming, and relocation are allowed and expected:

| Today                                                               | Becomes                                                                                                                            |
| ------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------- |
| `ForkToolsIT` (cli IT)                                              | `ForkIT`: constructor + `run()`, same four scenarios                                                                               |
| `VerifyToolsTest` (cli)                                             | `LockVerifierTest`: injected `JigCache` root replaces the static root parameter                                                    |
| `DescriptorToolsTest` (lock)                                        | `WorkspaceTest`; `jarModuleName` cases move to `JigCacheTest`                                                                      |
| `LockGeneratorTest` (lock)                                          | split: coverage to `BomTest`, `cachedGav` to `JigCacheTest`, `Argfile.parse` to `ResolutionTest`; the file is deleted once emptied |
| `CompileOrderTest` (cli)                                            | relocates to lock, targeting `Workspace`'s package-private order seam; expected orders and the cycle message unchanged             |
| `BomToolsTest` (lock)                                               | `BomTest`                                                                                                                          |
| `LockGeneratorIT` (lock IT)                                         | constructor re-point (`JigTool` injection), assertions unchanged                                                                   |
| `TestVerbTest` (cli)                                                | mechanical constructor re-point (`JigTool` injected); the `forkTimeout` validation assertions stay                                 |
| `MainTest`, `BuildCommandIT`, `LockCommandIT`, `TestCommandIT`      | unchanged: grammar, exits, messages are the pins                                                                                   |
| `ErrorToolsTest`, `DigestToolsTest`, `JigToolTest`, `KalyxLockTest` | unchanged                                                                                                                          |

## Waves

Risk and dependency order. Each wave: one implementer, conventional
commits on `feat/suites-and-lock`, a green quiet `./mvnw -q clean
verify` with the coverage floors, a scoped fresh re-review, then push
and settle. No wave starts before the previous wave's verdict.

1. **Gateways:** `Javac` (kills the triplication) and `Fork` (the
   process object). Call sites re-point; `ForkTools` deleted.
2. **`Resolver` + `Resolution`:** one resolve, one argfile type,
   try-with-resources lifecycle, `empty()` replaces the nulls. Verbs
   take `JigTool` in their constructors and the rims become the
   composition root. `ResolveTools`, `Argfile`, `BuildVerb.resolve`,
   and cli's `Resolution` deleted.
3. **`JigCache` + `LockVerifier`:** cache knowledge unified; the verify
   gate becomes an object. `VerifyTools` deleted.
4. **`Workspace` + `WorkspaceModule` + `Bom`:** the domain core.
   `DescriptorTools`, `BomTools`, `CompileOrder`, and `LockGenerator`'s
   statics deleted.
5. **`Suite` + thin verbs:** the aggregate remodel lands end-to-end;
   `TestVerb`'s static web deleted; the `docs/spec` corpus updated to
   the shipped model.

## Left to the builder

- Exact constructor and method signatures beyond the ones the plan
  pins; the per-type method names the plan does not pin.
- Whether the topological sort stays a package-private order seam on
  `Workspace` or folds fully into `compileAll` (the relocated tests
  need a seam).
- `Resolver`'s two message contexts as overloads or a label parameter.
- `Resolution`'s joined-string accessor names.
- `Javac`'s failure-label parameter shape.
- Any test-seam detail not listed above, provided assertions and
  expected messages never change.
