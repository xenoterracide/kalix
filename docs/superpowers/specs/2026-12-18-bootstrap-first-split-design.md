<!--
SPDX-FileCopyrightText: 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Bootstrap-first split design

Date: 2026-12-18. Status: approved.

## Intent

Replace kalix#204 with six stacked, reviewable PRs. Preserve the full
product scope. Deliver unlocked build and test first so Kalyx can approach
self-hosting before lock enforcement exists.

The human found the 83-file published PR and 116-file local diff too large
to review. The human chose to split every feature, allow unlocked builds
and tests temporarily, and revisit that policy after self-hosting.

## Approaches

### Require a lock first — rejected

The current code fails build and test when the canonical lock is absent.
This gives one trust model and simple verification. It also forces the
lock model and generator into the first useful PR. The human rejected
this contract for the bootstrap phase.

### Create a missing lock implicitly — rejected

Build and test could generate a missing lock and verify later runs. This
preserves a committed lock after the first run. It also makes compilation
write repository state and still requires lock generation before build.
The human chose unlocked resolution instead.

### Allow unlocked resolution temporarily — picked

Build and test resolve the BOM without reading or writing a lock when the
canonical lock is absent. A present lock selects exact resolved-set and
SHA-256 verification. Only `run lock` writes the lock.

This permits user-facing build and test PRs before the lock PRs. It adds
a temporary second trust model. The fallback can be removed after Kalyx
builds and tests itself.

### Lock-first branch order — rejected

The original order was lock model, lock command, bounded resolver, build,
and test. It followed the old required-lock contract. It does not fit the
new bootstrap contract.

### Build-first branch order — picked

Use unlocked build, the dogfooding reorganization, unlocked test, lock
model, lock command plus strict verification, and bounded resolver. Every
PR has a compiling, tested result. Later PRs consume earlier interfaces
instead of replacing them with parallel implementations.

## Goals

- Six stacked PRs with narrow final diffs.
- One active review at a time.
- Unlocked `run build` and `run test` before lock enforcement.
- One resolution per verb invocation.
- The same suite and compilation code for unlocked and locked resolutions.
- A present valid lock always enables strict verification.
- Only `run lock` creates or replaces `.local/share/klx/kalyx.lock`.
- Preserve failure-atomic class output and forked whitebox suites.
- Add the approved bounded resolver in the final PR.
- Keep all work from the integration branch available for extraction.

## Non-goals

- No automatic lock creation or update from build or test.
- No `--unlocked` flag or permanent mode setting.
- No unlocked mode selected to bypass a malformed existing lock.
- No implicit production compilation from `run test`.
- No stale-lock detector or `run lock --check` in this stack.
- No automatic resolver retry or resume.
- No packaging, wrappers, migration, hooks, `add`, `fetch`, or layering.
  The one exemption: the repository's temporary `klx` script, a bridge
  that retires when the `run` shim lands; the consumer-ready wrapper
  stays out of this stack.
- No rewrite of dated design records to describe intermediate PR states.

## Anti-goals

- Do not manufacture an in-memory `KalyxLock` for an unlocked invocation.
- Do not resolve the BOM and then resolve the same invocation again.
- Do not make `Suite` depend on lockfile persistence.
- Do not land `run lock` while build and test ignore its output.
- Do not split tests away from the behavior they prove.
- Do not push more commits to the superseded integration PR.
- Do not force push, rebase the stack, or merge without explicit approval.

## Resolution contract

A shared concrete `ResolutionPlan` owns BOM-versus-lock selection. Its
first version resolves only the BOM. The lock PR adds the presence check
and strict path without changing downstream compilation or suite inputs.

### Unlocked resolution

When `.local/share/klx/kalyx.lock` is absent:

1. Read `.config/klx/pom.xml` and its exact BOM constraints.
2. Resolve that BOM closure once through jig.
3. Return the open `Resolution` to the verb.
4. Compile or run suites without lock verification.
5. Do not create or update any lockfile.

The current exact-only BOM rule still applies to direct constraints.
Transitive versions and bytes are not checked against a committed lock.
The specs must not call this mode reproducible or verified against
committed SHA-256 hashes.

A legacy project-root `kalyx.lock` remains ignored. Its presence does not
block unlocked resolution.

### Locked resolution

When the canonical lock exists:

1. Read and validate it. Malformed, unreadable, or indeterminate input
   fails. Never fall back to the BOM.
2. Resolve its exact pins once, recording true GAVs for cold caches.
3. Reject missing and extra resolved artifacts.
4. Verify every resolved artifact against its committed SHA-256.
5. Return the verified open `Resolution` to the verb.

Only `LockVerb` calls `KalyxLock.write`. Existing locks are never updated
as a build or test side effect.

### Resolved closure

`Resolution` must expose the full module closure, not only root
`addModules` and filename-based `jarFor` queries. It provides:

- module names across the resolved module path;
- a module-name-to-path lookup;
- existing root modules and module path for compiler and fork arguments.

Derive the view with JPMS `ModuleFinder` from the resolved paths. The
suite needs leaf modules such as `org.junit.jupiter.api`, which root
`addModules` may omit.

`Suite.defaultFor` consumes this resolved-closure view. It adds reads to
resolved modules not already required by the built descriptor. It locates
`org.junit.platform.console` through the resolved module map. A nonempty
resolution without that module still fails. Replace the old `the lock
pins no artifacts` message with a missing-framework diagnostic that names
the unresolved console module; unlocked invocations have no lock to
blame. No scope record is needed for the unlocked BOM closure. The same
API accepts a verified locked closure in PR5.

Each verb owns and closes one `Resolution`. `run test` does not invoke
`BuildVerb` or reuse an argfile from another process. Its existing
requirement for previously compiled production classes stays unchanged.

### Picocli adapter boundary

PR1's `BuildCommand` parser adapter and `BuildVerb` behavior class reflect the
currently used picocli mutable-field injection. They are not a permanent
architectural segregation or consumer-ready contract. These internal class
names and boundaries may be collapsed or renamed when a supported picocli
immutable-construction or binding API is adopted. Upstream support is
prospective; no dependency change or PR1 rename is included. Later slices
must not preserve `*Command`/`*Verb` splits merely for consistency. The public
grammar and use-case promises do not depend on these internals.

## Stack

### PR1: unlocked `run build`

Base: `develop`. Branch: `split/01-unlocked-build`.

Deliver:

- engine and CLI module wiring beside the existing config module;
- BOM parsing and in-process jig resolution;
- `ResolutionPlan` with unlocked resolution only;
- workspace compilation and `StagedCompileOutput`;
- picocli `run build`, common error boundary, and exit codes;
- cold-cache unlocked build without a preceding `run lock`;
- no lockfile creation;
- bounded test-only `CliProcess` and its regression;
- the `klx` wrapper, mvnw-style, assembling the module path from the
  reactor output until the `run` shim lands.

**2026-12-24 round-ten amendment:** the human requires a README that
tells a user how to run the tool at merge. The `klx` wrapper, the README
run story, and the direct-run job's `./klx` invocation move into this
PR; PR2 keeps the layout audit, the dogfood configs, and the
`./klx build .` gate.

Carry the uncommitted staging commit-point fix and test-harness lifecycle
fixes here. Omit `Resolver.resolve(List<LockedArtifact>)`, `JigCache`
lock-location writes, `LockVerifier`, lock commands, and suite code.

Tests prove basic build, cold-cache build, wildcard rejection, failure-
atomic output, stale-class removal, diagnostics, and no lock write.
Development Maven commands retain an OS-level timeout.

### PR2: dogfooding reorganization

**2026-12-24 amendment:** PR2 was unlocked `run test`. The human's
round-eight feedback redefined it: PR1 must support basic dogfooding —
"I can compile myself" — on conventional `<dir>/src/main/java` modules,
and this PR makes this repository that proof with configuration and no
new feature code.
Round-nine feedback: a hand-built `java --module-path` command is not a
usable way to run the tool, so a `klx` wrapper — the mvnw pattern —
bridges until the `run` shim lands; round ten moved it into PR1.
Unlocked `run test` moves to PR3; the lock and resolver PRs shift to
PR4–PR6.

Base: PR1. Branch: `split/02-dogfood-reorg`.

Deliver:

- a layout audit conforming every production source set to
  `<dir>/src/main/java`, moving any that miss it;
- `.config/klx/pom.xml` with the exact-version BOM the production
  descriptors require, plus `<modules>` root-relative paths when the
  pom should choose instead of discovery;
- `out/` ignored;
- `./klx build .` on this repository, after a bounded reactor build:
  exit 0, classes under `out/module/<name>/classes`, no canonical lock;
- no new production or test code.

### PR3: unlocked `run test`

Base: PR2. Branch: `split/03-unlocked-test`.

Deliver:

- full resolved-module metadata on `Resolution`;
- resolution-based `Suite.defaultFor`;
- whitebox suite patch compilation and `ForkedSuiteJvm`;
- `run test` using the shared unlocked plan;
- real JUnit/Platform 6.1.3 fixtures without version substitution;
- process-tree, output, interruption, and timeout regressions.

Unlocked tests start without `run lock` and assert no lockfile appears.
Move locked digest assertions to PR5. Keep production descriptors free of
test dependencies and engine code off the suite child command.

### PR4: strict lock model

Base: PR3. Branch: `split/04-lock-model`.

Deliver:

- replace `module/config` with `module/lock`;
- strict `KalyxLock`, `LockedArtifact`, and `AdvisoryState` persistence;
- canonical-path parent creation and JSON/schema tests;
- reactor and coverage wiring.

Engine and CLI remain unlocked and have no lock-module dependency. This
PR ships a tested persistence model, not `run lock` or lock enforcement.
Update only model, schema, and configuration-path documentation here.

### PR5: `run lock` and strict build/test

Base: PR4. Branch: `split/05-locked-verification`.

Deliver together:

- `LockGenerator`, `LockVerifier`, `DigestTools`, and `JigCache`;
- `Resolver.resolve(List<LockedArtifact>)` with cold-cache GAV mapping;
- `run lock` as the sole lock writer;
- locked selection in `ResolutionPlan`;
- exact resolved-set and SHA-256 verification for build and test;
- locked cold-cache success and tamper regressions;
- malformed-existing-lock failure without unlocked fallback.

A legacy root lock with no canonical lock now yields an unlocked build,
not the old missing-lock failure. Move lock-absence assertions from
`LockVerifier` unit tests into plan and verb behavior tests. Keep
`Suite.defaultFor` resolution-based.

Carry all remaining uncommitted resolved-set, cold JUnit 6.1.3, and locked
verification fixes here.

### PR6: bounded resolver

Base: PR5. Branch: `split/06-resolver-bound`.

Implement the approved resolver design:

- one fresh resolver worker JVM per invocation;
- a five-minute lifecycle deadline covering launch, execution, reaping,
  and output capture;
- execution cutoff at 4m55s and a five-second cleanup reserve;
- process-tree destruction on timeout or interruption;
- exit 1 with captured diagnostics and no retry;
- no `Resolver(JigTool)` production path;
- package-private worker seams for fake-provider and cleanup tests.

BOM module lookup, parent cache writes, and argfile I/O remain outside
the closure-resolution deadline. Do not claim every jig operation is
bounded. Report an unkillable OS survivor instead of waiting forever.
Controlled tests use killable trees and assert no survivors.

No class preloading: loading jig's non-exported classes is the coupling
the module system exists to prevent. The observed cold-resolution deadlock
is accepted until PR6's bounded resolver owns the risk. Until then this
remains an explicit interim limitation, not a resilience claim.

## Documentation ownership

Use cases under `docs/use-cases/` are living documents for the consumer-ready
product promise, including first consumer-ready/1.0 requirements where
documented. They are not records of current PR work. They may evolve when the
consumer-ready promise changes; implementing behavior is not itself a reason
to edit them. Do not add Current, PR, or temporary implementation labels.
Later PRs must evaluate consumer-ready impact as features land.

Current technical behavior belongs in `docs/spec/`. Temporary rationale
belongs in this design. PR/test evidence belongs in the Superpowers plan and
ledger. Each PR updates only its owning technical spec sections:

- PR1: unlocked build, staging, and compilation contracts.
- PR2: conventional layout conformance and dogfood build configuration.
- PR3: unlocked suites and process lifecycle contracts.
- PR4: lock JSON, schema, and persistent-state location.
- PR5: lock generation, strict selection, resolved-set verification, and
  locked cold-cache behavior.
- PR6: resolver deadline, cleanup, and timeout contracts.

Unlocked resolution is temporary bootstrap behavior in this design. The
future self-hosting milestone is Kalyx building and testing this repository
with Kalyx. Requiring a lock after that milestone is a separate design change,
not a silent behavior change in this stack.

### Consumer-ready use-case compatibility

This analysis preserves existing target requirements and assigns no versions.
Temporary unlocked bootstrap behavior is not promoted to the consumer-ready
contract. Strict locks, suites, wrappers, hooks, migration, and other future
features require consumer-ready evaluation as they land. An existing Future
label alone does not make a feature mandatory 1.0.

| Use case | Compatibility and promise impact                                                                                                                    |
| -------- | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| UC-001   | Preserve locked, reproducible build and test. Unlocked slices do not change that promise; strict behavior is evaluated when it lands.               |
| UC-002   | Preserve dynamic ranges. Exact-only bootstrap parsing is a slice limitation, not a consumer-ready restriction.                                      |
| UC-003   | Git-hook workflows remain outside this split. Landing them later requires consumer-ready evaluation, not an automatic Current row or version claim. |
| UC-004   | Migration remains outside this split; no promise or version assignment changes.                                                                     |
| UC-005   | The shared-configuration target remains unchanged by internal persistence and module wiring.                                                        |
| UC-006   | Strict committed-lock clone-and-go remains the target. Temporary unlocked installed-run behavior is not promoted to the consumer-ready contract.    |
| UC-007   | Exact pins and SHA-256 offline behavior remain the target. Unlocked mode is not offline readiness.                                                  |

Use cases may evolve when the consumer-ready promise changes. This split needs
no use-case edits because it changes no such promise. A slice that boxes out
a preserved target outcome must be redesigned.

Historical design and plan records stay unchanged. Carry only records
needed by their owning PR. Integration review reports under
`.superpowers/` are not product documentation.

## Git and review strategy

Preserve `feat/suites-and-lock` and its uncommitted fixes as the local
integration source. Do not push it again. Build each slice in its own
worktree from the preceding branch. Use file-level extraction and small
rewrites rather than replaying all 77 commits.

Open each replacement PR as a draft. Settle draft checks with
`ghb pr verify`, review its diff, mark it ready, and settle the full
checks. A fresh reviewer examines each PR before its merge prompt. Only
the current PR is ready for human review.

After each squash merge, retarget the next PR to `develop` and merge
`origin/develop` into it. Do not rebase or force push. Repeat for the
remaining stack.

Close kalix#204 as superseded only after the first replacement draft is
open and links the split design. Closing the old PR does not authorize
any merge. Every replacement merge needs its own explicit approval.

## Verification and coverage

- Run RED and focused GREEN checks for each behavior.
- Run one bounded clean verify before each PR review.
- Treat GNU timeout exits 124/137 or surviving test processes as failure.
- Keep successful commands quiet except expected negative diagnostics.
- Maintain merged coverage floors: lock >=0.90, engine >=0.90, cli >=0.92.
- Prove unlocked build and test create no lock.
- Prove malformed present locks never select unlocked resolution.
- Prove locked builds and tests reject missing, extra, and bad-digest
  artifacts before downstream work.
- Prove each PR has no dependencies on later slices.

## Left to the builder

- Exact `ResolutionPlan` signatures and package-private test seams.
- The resolved-module map representation and JPMS lookup details.
- Minimal file extraction from the integration source.
- Exact diagnostics for unreadable existing locks under the new policy.
- Per-PR implementation plans and commit boundaries.
- Whether historical records travel with their feature or remain only on
  the local integration branch.
