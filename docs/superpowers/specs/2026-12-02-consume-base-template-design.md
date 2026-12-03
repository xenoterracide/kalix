<!--
SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Design: consume base-template

Date: 2026-12-02. Status: awaiting approval.

## Intent

Kalyx's build scaffolding was hand-copied from base-template in April 2026 and
drifted. Adopt the copier template. Template releases then flow in as Renovate
PRs, as they do for java-commons and semver.

## Why now

The project restarts. Renovate kept dependencies fresh, but the pom predates
every template improvement since April: enforcer rules, four checkstyle
executions, test-whitebox/testFixtures/testIntegration source sets, sources
jar, dependency analyze, pnpm tooling.

## Goals

- Render base-template `v26.12.0` into the repo. Own a `.copier-answers.yml`.
- Carry the shared build shape and tooling: pnpm, lint-staged, REUSE, hooks in
  `.config/git/hooks`.
- Keep consumer-owned content: `module/config`, `spec/`, `docs/`.

## Non-goals

- No changes to base-template.
- No new Kalyx features.

## Anti-goals

- Renaming the package `com.xenoterracide.kalyx` or the artifact `kalyx-config`.

## Approaches

1. Adopt via copier at the tagged release. Updates arrive as Renovate PRs;
   conflicts resolve by hand per release. Picked: cheapest to maintain, and two
   consumers prove the flow.
2. Keep hand-copied files, re-sync by hand. Rejected: no update flow. Drift is
   what got us here.
3. Extend base-template with a `LicenseRef-AllRightsReserved` choice, then
   adopt with it. Dropped: the user picked PolyForm instead (2026-12-02).

## User decisions

- Java license:
  `PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0`.
  Java headers re-annotate from `LicenseRef-AllRightsReserved`. The pom
  `<licenses>` renders both PolyForm licenses.

## Calls

Correct any of these:

- Adopt at `v26.12.0`. Latest tag; equals template develop.
- Answers: `template_type: java`, `project_name: kalix`,
  `project_title: Kalyx`, `include_skeleton: false`, `project_kind: cli`,
  `java_group_id: com.xenoterracide`, `java_module: config`,
  `java_version: 0.1.0`, `npm_scope: ''`,
  `docs_license: CC-BY-NC-SA-4.0`.
- Purpose text: "Kalyx is a build system and dependency manager for the Java
  ecosystem." Usage text: "Kalyx is in development. See `spec/` for the
  design."
- The pom renders `kalix-parent` (was `kalyx-parent`). Re-layer after the
  render: `<modules>module/config</modules>`, `kalyx-config` in
  dependencyManagement, and `maven.compiler.release` 25 over the template's 21. The old pom managed immutables and snakeyaml-engine; no source imports
  them, so that plumbing drops.
- Tooling swaps to the template's: Yarn PnP to pnpm. Delete `.pnp.cjs`,
  `.pnp.loader.mjs`, `.yarn/`, `yarn.lock`, `node_modules/`, and
  `.prettierrc.cjs`. Drop the `.share` submodule and `.gitmodules`.
- Delete the untracked leftovers under `module/resolver/`.
- `.config/agent/project.yaml` renders from the template: repo `kalix`,
  tracker XTC.
- `AGENTS.md` re-renders from the template. The current one still describes
  the Yarn and `.share` layout.
- `README.md` is skip-if-exists. The stub stays until rewritten by hand.
- `.github/workflows/` adopts the staged renders. The token-scope premise
  from early planning was wrong — the agent token carries workflow
  scope — so the workflows are copied and pushed from the branch, not
  hand-copied after merge.

## Left to the builder

- Run `npm run contribute`, then `./mvnw verify`.
- Re-annotate `.java` headers to PolyForm.
- Pass REUSE lint and prettier before the PR.
