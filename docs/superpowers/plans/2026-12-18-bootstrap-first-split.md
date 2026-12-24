<!--
SPDX-FileCopyrightText: 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Bootstrap-first Split Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `subagent-driven-development` (recommended) or `executing-plans` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace kalix#204 with six small PRs that deliver unlocked build and test, a dogfooded repository, optional strict locks, and bounded resolution.

**Architecture:** Extract each slice from the preserved integration worktree. A concrete `ResolutionPlan` resolves once per verb. `Resolution` exposes the full module closure, so compilation and suites consume the same result in unlocked and locked modes.

**Tech Stack:** Java 25, JPMS, Maven reactor, JUnit 6.1.3, AssertJ, picocli, Netflix jig, JaCoCo, AsciiDoc, GNU `timeout`.

**Spec:** `docs/superpowers/specs/2026-12-18-bootstrap-first-split-design.md`

## Global Constraints

- Final grammar is `run <lock|build|test> <project-root>`; exits are 0/1/2 and 3 remains reserved.
- No `--unlocked` flag, permanent mode setting, implicit lock write, or automatic resolver retry.
- Absent canonical lock means unlocked BOM resolution. Present valid lock means exact resolved-set and SHA-256 verification.
- Malformed, unreadable, or indeterminate canonical lock input fails. Never fall back to unlocked resolution.
- Canonical lock: `.local/share/klx/kalyx.lock`. Ignore legacy root `kalyx.lock`.
- Only `run lock` writes the canonical lock. Build and test never create or update it.
- Resolve once per verb invocation and close one `Resolution`. `run test` does not invoke `run build`.
- Exact-only BOM input remains a temporary Renovate-era constraint. Dynamic ranges remain valid future behavior.
- Unlocked mode is temporary bootstrap behavior until Kalyx builds and tests itself. Do not call it reproducible or verified against committed hashes.
- Whitebox suites fork without engine code on the child command. Production descriptors stay test-free.
- Failed compilation preserves last-good output. Successful compilation removes stale classes.
- Add no dependency beyond the integration source. Add no interface without a second implementation.
- Merged instruction coverage floors are lock 0.90, engine 0.90, cli 0.92 when each module exists.
- Successful clean verify stays quiet except expected negative-path diagnostics.
- Every Maven/test command uses `timeout --signal=TERM --kill-after=15s` with a stated bound. Exit 124/137 or surviving children fails without automatic retry.
- Use `git c` with trailer `Assisted-by: Kimi:kimi-k3.1-pro`. Never force push or rebase.
- Keep only one PR ready for review. Each merge needs the explicit `Approved, merge` choice for that PR's current state.
- Use cases are living consumer-ready target specs, not records of current PR work. They may evolve when the consumer-ready promise changes; implementing behavior alone is not a reason to edit them.
- Do not add Current, PR, or temporary implementation labels. Analyze each slice for compatibility and consumer-ready promise impact. Redesign any slice that boxes out a preserved target outcome.
- Keep PR1's `docs/use-cases/` diff empty. Later PRs also require an empty diff unless they deliberately change the consumer-ready promise with rationale and review evidence; do not invent version assignments.

## Review Focus

- **Absent, legacy, malformed, and valid locks:** Tasks 1 and 5 pin unlocked fallback, legacy ignoring, malformed failure, and strict selection.
- **Real-jar dogfooding:** Task 2 delivers a `klx` wrapper and compiles this repository through it.
- **Nonempty closure without JUnit Console:** Task 3 proves a resolved commons-only closure still fails suite execution.
- **Cold cache with real JUnit 6.1.3:** Tasks 3 and 5 prove unlocked and locked paths without version substitution.
- **Compilation or staging failure:** Task 1 preserves last-good output and never restores a partially deleted backup.
- **Resolver expiry and interruption:** Task 6 reserves cleanup time, retains output, and leaves no controlled survivor.

## Shared PR Gate

Use this gate in every task after focused GREEN evidence:

1. Commit with `git c` and push with `git p`. Open a draft PR if none exists.
2. Sync with `ghb pr sync`, then run `ghb pr verify` on the draft.
3. Run `timeout --signal=TERM --kill-after=15s 10m ./mvnw -q clean verify` once. Fix and push any failure manually; never retry a timeout automatically.
4. Extract fresh XML test totals and merged coverage from that run. Confirm no surviving Maven/test processes and `git dc` exits 0. Check `git diff origin/develop...HEAD -- docs/use-cases`: PR1 requires no output; later PRs permit only an intentional consumer-ready promise change with rationale and review evidence.
5. Review the raw diff. Mark ready with `gh pr ready`, then run `ghb pr verify` again.
6. Dispatch a fresh scoped reviewer. Fix Critical and Important findings, rerun the affected gate, and push before completion claims.
7. Post `[kalix#NNN](url)` and request `Approved, merge`, `Review comments submitted`, or `Hold`.
8. Do not start the next task until the current PR merges. Update `origin/develop` before creating the next worktree.

---

### Task 1: PR1 — unlocked `run build`

**Files:**
- Create: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/lock/ResolutionPlan.java`.
- Extract/modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/{jig,workspace,internal}/**` and `engine/lock/Bom.java`.
- Extract/modify: `module/cli/src/main/java/**`, omitting `Lock*` and `Test*` classes.
- Modify: root `pom.xml`, engine/CLI POMs, and both production `module-info.java` files.
- Test: `module/cli/src/testIntegration/java/com/xenoterracide/kalyx/cli/{BuildCommandTest,CliProcess,CliProcessTest}.java`.
- Test: `module/cli/src/test/java/com/xenoterracide/kalyx/cli/MainTest.java` with lock/test cases removed.
- Test: engine BOM, resolver, workspace, and staging tests from the integration source.
- Docs: the split spec/plan plus PR1-owned technical specs. Do not modify use cases.

**Interfaces:**
- Produces: `ResolutionPlan(JigTool jig)` and `Resolution resolve(Path projectRoot)`.
- PR1 implementation reads `<root>/.config/klx/pom.xml`, maps `Bom.pins(jig)`, and returns `new Resolver(jig).resolve(pins)`.
- Produces: `BuildVerb(Path root, JigTool jig).execute()` using one try-with-resources around that resolution.

- [ ] **Step 1: Preserve the source and create the PR1 worktree**

Record integration HEAD and `git diff` under `/tmp/opencode/`. Include the untracked `CliProcessTest.java`. Do not commit or push the integration branch.

Create an isolated worktree from current `origin/develop`. Copy the approved split spec and this plan. Extract only PR1 files. Keep the existing config module. Omit lock-model dependencies, lock commands, suite code, and historical review reports.

Add a temporary `ResolutionPlan` failure body only as compile scaffolding. Do not commit RED scaffolding.

- [ ] **Step 2: Write unlocked build tests and observe RED**

Add `BuildCommandTest.runBuildWithoutALockResolvesTheBomAndWritesNoLock`:

- no canonical or legacy lock exists before invocation;
- real BOM and real jig resolve the sample;
- exit 0 and expected production classes exist;
- `.local/share/klx/kalyx.lock` does not exist afterward.

Add a cold-cache variant with isolated empty `XDG_CACHE_HOME`. Add `runBuildIgnoresALegacyRootLock`, which places a syntactically invalid legacy root lock and still builds unlocked without creating a canonical lock.

Keep existing staging, wildcard, diagnostic, and `CliProcess` timeout regressions. Carry the `CHECKSTYLE.OFF/ON: UncommentedMain` markers around the intentional hanging child.

Run:

```bash
timeout --signal=TERM --kill-after=15s 120s ./mvnw -q -pl module/cli -am test-compile failsafe:integration-test failsafe:verify '-Dit.test=BuildCommandTest' -Dfailsafe.failIfNoSpecifiedTests=false
```

Expected: exit 1 at the temporary plan failure or the old missing-lock behavior. Record the log and failing assertion.

- [ ] **Step 3: Implement the unlocked plan and build path**

Implement `ResolutionPlan.resolve(Path)` exactly as the Interfaces block states. Change `BuildVerb` to consume it without reading or verifying a lock. Register only `build` in `RunCommand`. Change build CLI text to describe BOM resolution, not lock verification.

Include the staging commit-point fix: successful replacement is the commit point, later backup cleanup is best effort, and no rollback uses a partially deleted backup.

Do not add `Resolver.resolve(List<LockedArtifact>)`, `JigCache`, `LockVerifier`, or any lock-module dependency.

- [ ] **Step 4: Verify focused GREEN and update PR1 docs**

Rerun Step 2. Run `MainTest`, `BomTest`, `ResolverTest`, `JigToolTest`, `WorkspaceTest`, `CompileOrderTest`, `JavacTest`, `StagedCompileOutputTest`, and `CliProcessTest` with 120-second focused bounds.

Expected: all selected tests exit 0; no lockfile is created; formerly hanging cold resolution terminates normally.

Update spec 01/02/06/07/09/11 only for unlocked build behavior and staging. Mark strict lock verification as Future. Do not copy unrelated corpus rewrites. Analyze all seven living use cases for compatibility and consumer-ready promise impact, especially UC-001 and UC-006. This PR changes no consumer-ready promise, so do not edit use cases or add Current rows. Keep test evidence in this plan and verify the `docs/use-cases/` diff is empty.

- [ ] **Step 5: Commit, publish the draft, and close the old PR**

Commit `feat(cli): build without a dependency lock` with the required trailer. Push `split/01-unlocked-build` and open a draft against `develop` with a body covering unlocked bootstrap behavior, atomic output, cold resolution, and the split design.

After that draft exists, close `[kalix#204](https://github.com/xenoterracide/kalix/pull/204)` as superseded. Its closing comment links the replacement PR and the split design. Do not push the integration branch.

- [ ] **Step 6: Run the shared PR gate**

Expected: clean engine coverage >=0.90 and CLI coverage >=0.92; fresh tests/static checks pass; no lock module exists yet. Notify the human and wait for explicit merge approval.

---

### Task 2: PR2 — dogfooding reorganization

**2026-12-24 amendment:** this task replaces the original "unlocked
`run test`" PR2, which moves to Task 3. The human's round-eight feedback
requires basic dogfooding — kalyx compiling this repository — before new
feature code. Round-nine feedback: the hand-built module-path command is
not a usable run story, so this task also delivers a `klx` wrapper, the
mvnw pattern, until the `run` shim lands.

**Files:**
- Create: `klx`, an mvnw-style wrapper assembling the module path from the reactor output and execing the cli module — the runnable face until the `run` shim; shellcheck-clean, SPDX header.
- Create: `.config/klx/pom.xml` with the exact-version BOM the production descriptors require, plus `<modules>` root-relative paths to choose subprojects explicitly instead of discovery.
- Move: any production source set that misses `<dir>/src/main/java`; none expected, so record the audit.
- Modify: the ignore list for `out/` build output.
- Modify: the direct-run step in `.github/workflows/build.yml` to invoke the wrapper.
- Docs: spec 02/05 current-behavior notes only where the audit result changes them. Evaluate consumer-ready impact without adding Current/PR labels.
- No new production or test code.

- [ ] **Step 1: Audit the layout against the convention**

List every production module's source root. Require `<dir>/src/main/java`. Move any that miss it and note the move; an empty move list is a valid audit result.

- [ ] **Step 2: Add the dogfood configuration and the wrapper**

Write `.config/klx/pom.xml`: `dependencyManagement` entries with exact versions for every module the production descriptors require, and `<modules>` root-relative paths when the pom should choose instead of discovery. Add `out/` to the ignore list.

Write the `klx` wrapper: locate the cli and engine jars in the reactor output, assemble the dependency module path, and `exec java --module-path … --module com.xenoterracide.kalyx.cli/com.xenoterracide.kalyx.cli.Main "$@"`. It must require no hand-built path from its caller, and it must fail with a diagnostic naming the missing build when the reactor output is absent.

- [ ] **Step 3: Prove the wrapper compiles this repository**

Build the reactor output under the shared bound, then run `./klx build .` from this repository's root. Require exit 0, classes under `out/module/<name>/classes`, and no canonical lock. Then flip the direct-run step to `./klx --version` and `./klx --help`. This run is the task's gate: a failure names the missing configuration, so fix it and rerun.

- [ ] **Step 4: Commit and run the shared PR gate**

Commit `chore: dogfood the kalyx build with configs and a klx wrapper` with the required trailer. Push `split/02-dogfood-reorg` and open its draft against merged `develop`.

Expected: `./klx build .` stays exit 0, Maven floors stay green, and no production or test code changed. Notify and wait for merge approval.

---

### Task 3: PR3 — unlocked `run test`

**Files:**
- Modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/jig/Resolution.java`.
- Extract/modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/suite/{Suite,ForkedSuiteJvm}.java`.
- Extract/modify: `module/cli/src/main/java/com/xenoterracide/kalyx/cli/{TestCommand,TestVerb}.java` and `RunCommand.java`.
- Test: `module/engine/src/test/java/com/xenoterracide/kalyx/engine/{jig/ResolutionTest,suite/SuiteTest}.java`.
- Test: `module/engine/src/testIntegration/java/com/xenoterracide/kalyx/engine/suite/**`.
- Test: `module/cli/src/testIntegration/java/com/xenoterracide/kalyx/cli/TestCommandTest.java` and `module/cli/src/test/java/com/xenoterracide/kalyx/cli/TestVerbTest.java`.
- Docs: PR3-owned suite/process technical specs. Evaluate consumer-ready impact without adding Current/PR labels.

**Interfaces:**
- Consumes: `ResolutionPlan.resolve(Path)` from Task 1.
- Produces: `Resolution.moduleNames(): Set<String>` and `Resolution.pathFor(String module): Optional<Path>` derived with JPMS `ModuleFinder`.
- Produces: `Suite.defaultFor(String dir, ModuleFacts facts, Resolution resolution)`.
- `Suite.defaultFor` uses all resolved modules except those already required by `facts` and locates tool module `org.junit.platform.console` through `pathFor`.

- [ ] **Step 1: Create the PR3 worktree from merged develop**

Extract PR3 production and test files from the integration source. Remove lock-model imports and lock-based setup from the new tests. Keep PR1 behavior unchanged.

- [ ] **Step 2: Write resolved-closure and unlocked-suite tests**

Add `ResolutionTest` cases proving:

- `moduleNames` contains a leaf module omitted from root `addModules`;
- `pathFor` returns that module's exact path;
- an empty resolution returns an empty set and `Optional.empty()`.

Add `SuiteTest.defaultForUsesResolvedLeafModules` and `runRejectsANonemptyResolutionWithoutConsole`. The latter uses a real or fixture commons-only resolution and expects a missing-framework diagnostic naming `org.junit.platform.console`, not `the lock pins no artifacts`.

Rewrite unlocked `TestCommandTest` cases to start without `run lock`, use unmodified JUnit/Platform 6.1.3, and assert no canonical lock appears. Include a cold-cache success case with isolated `XDG_CACHE_HOME`.

Run `ResolutionTest`, `SuiteTest`, and `TestCommandTest` under 120-second bounds. Expected: compilation failure for the new resolution API or behavioral failure from lock-dependent suite construction.

- [ ] **Step 3: Implement full-closure metadata and unlocked suites**

Derive an immutable module-name-to-path map from `Resolution.modulePath`. Implement both accessors. Replace `Suite.defaultFor`'s lock parameter with `Resolution`; compute reads from the full closure and existing descriptor requirements.

Check `org.junit.platform.console` presence instead of `!resolution.isEmpty()`. Replace the old lock-specific missing-framework message. Change `TestVerb` to use the shared unlocked plan once. Register `test` in `RunCommand`.

Do not read or write a lock. Do not invoke `BuildVerb`. Preserve built-production-class requirements, fork bounds, output capture, and process-tree cleanup.

- [ ] **Step 4: Verify focused GREEN and update PR3 docs**

Rerun Step 2. Run all suite unit/IT classes, `TestVerbTest`, and `CliProcessTest` under bounded commands. Repeat the unlocked cold JUnit 6.1.3 success path five times; require five exit-0 runs and no survivors.

Update spec 11 only for unlocked suite behavior, full-closure reads, and process lifecycle. Keep locked digest claims Future. Evaluate UC-001, UC-003, and UC-007 for compatibility and consumer-ready promise impact. Do not promote temporary unlocked behavior or invent version assignments. No use-case promise change is planned, so verify the `docs/use-cases/` diff is empty. Keep suite and process test evidence in this plan.

- [ ] **Step 5: Commit and run the shared PR gate**

Commit `feat(cli): run unlocked whitebox suites` with the required trailer. Push `split/03-unlocked-test` and open its draft against current `develop`.

Expected: clean engine >=0.90 and CLI >=0.92; real JUnit 6.1.3; no lock model dependency; no lockfile writes. Notify and wait for merge approval.

---

### Task 4: PR4 — strict lock model

**Files:**
- Create from integration: `module/lock/**`.
- Delete: `module/config/**`.
- Modify: root `pom.xml` and lock-model documentation.
- Test: `module/lock/src/test/java/com/xenoterracide/kalyx/lock/KalyxLockTest.java`.
- Docs: spec 01/03/04/06 model/schema/path sections only. Evaluate UC-005 consumer-ready impact without adding Current/PR labels.

**Interfaces:**
- Produces: strict `KalyxLock`, `LockedArtifact`, and `AdvisoryState` persistence.
- `KalyxLock.write(Path)` creates missing parents. Unknown JSON fields fail.
- Engine and CLI do not consume this module until Task 5.

- [ ] **Step 1: Create PR4 and run the model tests RED**

Create the worktree from merged develop. Add `module/lock` and its tests, replace the reactor's config module entry, and remove `module/config`. Do not change engine/CLI dependencies or behavior.

Run:

```bash
timeout --signal=TERM --kill-after=15s 120s ./mvnw -q -pl module/lock -am test
```

Expected before wiring: Maven cannot select the lock module or the lock tests do not compile. Record the failure. Complete only the reactor/model wiring needed for a focused run.

- [ ] **Step 2: Verify strict persistence GREEN**

Rerun the same command. Expected: all lock tests pass, including canonical parent creation, strict JSON, unknown-key rejection, schema values, and final newline.

Run unlocked `BuildCommandTest` and `TestCommandTest` under a 120-second bound. Expected: both remain green and create no lock. Engine/CLI POMs and descriptors still have no lock dependency.

- [ ] **Step 3: Document the model without claiming command support**

Document the strict schema and canonical persistent-state location. Mark `run lock` and present-lock enforcement Future. Do not change unlocked command behavior. Evaluate whether the persistence internals change UC-005's shared-configuration promise; no such change is planned, so verify the `docs/use-cases/` diff is empty.

- [ ] **Step 4: Commit and run the shared PR gate**

Commit `feat(lock): add strict lock persistence` with the required trailer. Push `split/04-lock-model` and open its draft.

Expected: lock coverage >=0.90, existing engine/CLI floors remain green, and no `run lock` command is registered yet. Notify and wait for merge approval.

---

### Task 5: PR5 — `run lock` and strict build/test

**Files:**
- Extract/modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/lock/{LockGenerator,LockVerifier,DigestTools}.java`.
- Extract/modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/jig/JigCache.java` and `Resolver.java`.
- Modify: `ResolutionPlan.java`, engine/CLI dependencies and descriptors.
- Extract/modify: `module/cli/src/main/java/com/xenoterracide/kalyx/cli/{LockCommand,LockVerb}.java` and `RunCommand.java`.
- Test: lock generator/verifier/digest/cache tests and `LockCommandTest`.
- Test: locked cases in `BuildCommandTest`, `TestCommandTest`, and `MainTest`.
- Docs: lock generation, selection, and verification technical specs. Evaluate consumer-ready impact without adding Current/PR labels.

**Interfaces:**
- Consumes: `ResolutionPlan.resolve(Path)` and lock persistence from Tasks 1–4.
- Adds: `Resolver.resolve(List<LockedArtifact> pins)` with true-GAV cold-cache mapping.
- `ResolutionPlan` keeps its public signature. It verifies internally on the locked path and returns the still-open `Resolution`.
- Only `LockVerb.execute()` writes `KalyxLock` to `<root>/.local/share/klx/kalyx.lock`.

- [ ] **Step 1: Write lock-selection and verification tests**

Add command tests proving:

- `run lock` creates the canonical file and parents, never a root lock;
- a valid canonical lock with an invalid BOM still builds through the locked path;
- a malformed canonical lock with a valid BOM fails before compilation and never falls back;
- a legacy root lock without a canonical lock remains ignored and unlocked;
- missing, extra, and digest-mismatched resolved artifacts fail before compilation, descriptor reads, or suite execution;
- locked cold-cache build and test use real exact pins and unmodified JUnit/Platform 6.1.3;
- downloaded tampering fails before downstream work.

Add `LockVerifierTest` cases for missing and extra actual resolved paths. Move lock-absence command assertions out of `LockVerifierTest`; absence is plan behavior now.

Run `LockCommandTest`, locked `BuildCommandTest`/`TestCommandTest` cases, and `LockVerifierTest` under 120-second bounds. Expected: `run lock` is usage exit 2, existing verbs ignore the lock, or new verifier classes do not compile.

- [ ] **Step 2: Implement one locked plan and the lock command**

Extract `LockGenerator`, `LockVerifier`, `DigestTools`, and `JigCache`. Restore `Resolver.resolve(List<LockedArtifact>)` and its true-GAV cache writes.

Extend `ResolutionPlan.resolve(Path)`:

```text
Files.notExists(canonical) -> unlocked BOM resolution
otherwise -> read canonical lock; any read/parse failure propagates
valid lock -> resolve exact pins once, verify actual set and every digest, return resolution
```

Do not catch locked failures into the unlocked branch. Both verbs retain one try-with-resources and call no separate verifier. `Suite.defaultFor` remains resolution-based.

Register `lock` in `RunCommand`. Only `LockVerb` invokes `KalyxLock.write`.

- [ ] **Step 3: Verify focused GREEN and update PR5 docs**

Rerun Step 1. Run all engine lock/jig tests, `MainTest`, and all CLI integration tests under 120-second bounds. Repeat the locked cold JUnit 6.1.3 success plus downloaded-tamper pair five times; require five exit-0 Maven runs and expected CLI outcomes each time.

Update specs 06/11 with lock generation, strict selection, resolved-set verification, and locked cold-cache behavior. Keep dynamic ranges and post-self-hosting policy Future. Evaluate UC-001, UC-002, UC-006, and UC-007 for compatibility and consumer-ready impact as strict locks land. Preserve documented target requirements without inventing version assignments or adding Current rows. No use-case promise rewrite is planned, so verify the `docs/use-cases/` diff is empty. Keep lock-selection and verification test evidence in this plan.

- [ ] **Step 4: Commit and run the shared PR gate**

Commit `feat(lock): verify locked builds and suites` with the required trailer. Push `split/05-locked-verification` and open its draft.

Expected: all three coverage floors pass; absent locks still permit unlocked commands; present locks always select verification; no build/test lock writes. Notify and wait for merge approval.

---

### Task 6: PR6 — bounded resolver worker

**Files:**
- Modify: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/jig/Resolver.java`.
- Create: `module/engine/src/main/java/com/xenoterracide/kalyx/engine/jig/{ResolverProcess,ResolverWorker}.java`.
- Modify: `ResolutionPlan` and `LockGenerator` only to construct the no-argument resolver.
- Test: `ResolverTest.java` and new `ResolverProcessTest.java`/`ResolverWorkerTest.java`.
- Test: authentic cold locked/unlocked CLI paths.
- Docs: resolver deadline, cleanup, and timeout technical specs. Evaluate consumer-ready impact without adding Current/PR labels.

**Interfaces:**
- Replaces `Resolver(JigTool)` with `Resolver()`.
- `ResolverProcess` owns worker launch, output drain, one shared deadline, and process-tree cleanup.
- Package-private test seams expose the total lifetime and cleanup reserve. Production values are five minutes and five seconds, so execution is 4m55s.
- `ResolverWorker` locates the real `JigTool`; package-private in-process seams retain fake-provider failure tests.
- Existing `ResolutionPlan(JigTool)` remains: BOM lookup still uses `JigTool`, while closure resolution uses `new Resolver()`.

- [ ] **Step 1: Write controlled worker lifecycle tests**

Use a short test deadline and controlled child that prints `before-timeout`, spawns a descendant, and stalls. Assert:

- failure occurs within the test bound;
- the execution cutoff reserves five seconds at the production five-minute scale;
- captured output contains `before-timeout`;
- the unretained argfile is deleted;
- the controlled root and descendant are gone.

Add interruption coverage proving process-tree cleanup and restored interrupt status. Keep nonzero-exit, malformed-argfile, provider-failure, and cleanup-suppression tests. Do not rely on an unkillable OS process.

Run the new tests under a 120-second OS bound. Expected: compilation failure because the worker boundary does not exist, or the old in-process resolver ignores the deadline.

- [ ] **Step 2: Implement the bounded worker**

Implement `ResolverProcess` with one shared deadline: five minutes total, execution cutoff at 4m55s, and the final five seconds reserved for forced termination, reaping, and output capture. Never wait past the deadline. Report any surviving process and captured output.

Implement `ResolverWorker` as the real-provider entry point. Move fake-provider tests to package-private worker seams. Replace `Resolver(JigTool)` with `Resolver()` and update `ResolutionPlan`/`LockGenerator`. Preserve public `resolve` methods, argfile ownership, nonzero diagnostics, exact pins, and verification order.

On interruption, destroy the tree and restore interrupt status. On timeout, return CLI exit 1 through the existing error boundary. Do not retry. Do not preload jig's internals: the deadline owns the cold-resolution deadlock risk PR1 accepted.

- [ ] **Step 3: Verify focused GREEN and update PR6 docs**

Rerun Step 1. Run all resolver/jig tests. Repeat authentic unlocked cold build/test success and the locked cold success/downloaded-tamper pair five times under 120-second bounds. Require no surviving processes.

Update specs 06/11 with the exact deadline and cleanup contract. State that BOM lookup, parent cache writes, and argfile I/O are outside the closure-resolution bound. Do not claim automatic resume. Evaluate all seven use cases for compatibility and consumer-ready promise impact. No promise change or version assignment is planned, so verify the `docs/use-cases/` diff is empty. Keep resolver lifecycle test evidence in this plan.

- [ ] **Step 4: Commit and run the final shared PR gate**

Commit `fix: bound jig resolution in a worker` with the required trailer. Push `split/06-resolver-bound` and open its draft.

Expected: all three coverage floors pass, controlled timeout/interruption tests pass, all six PRs' documented technical behavior is present, and no earlier unlocked/locked contract regressed. Any use-case diff must implement a deliberate consumer-ready promise change with rationale and review evidence; otherwise it must be empty. Notify and wait for explicit merge approval.

---

## Self-Review

- Spec coverage: Tasks 1–6 match the six approved PRs; docs, fixes, coverage, and old-PR closure have owners.
- Type consistency: `ResolutionPlan.resolve(Path)`, full-closure `Resolution`, resolution-based `Suite.defaultFor`, and no-arg `Resolver` retain one meaning across tasks.
- Review focus: every listed failure mode has a named regression in its owning task.
- Execution boundary: no task merges on its own or starts before the preceding PR merges.
- Proportion: the plan records decisions and evidence gates; implementers choose method bodies and mechanical extraction details.
