<!--
SPDX-FileCopyrightText: 2026 Caleb Cushing

SPDX-License-Identifier: CC-BY-NC-SA-4.0
-->

# Kalyx

Kalyx is a build system and dependency manager for the Java ecosystem.

## Use

Kalyx is in early development: `build` is the working verb. Build this
repository once, then run the CLI through the `klx` wrapper:

    ./mvnw package
    ./klx --help
    ./klx build <project-root>

`build` compiles every conventional subproject of a project —
`<dir>/src/main/java` with a `module-info.java`, flat at the root or one
container directory deep — and needs a `.config/klx/pom.xml` BOM. It
writes classes to `out/<subproject>/classes`, mirroring each
subproject's location, and never reads or writes a lock.

## Install

No releases yet. Build from source and run through `klx` as shown in
Use.

## Development

- [CONTRIBUTING.md](CONTRIBUTING.md) — human contributor guide
- [AGENTS.md](AGENTS.md) — guide for AI agents

## License

Project code: [PolyForm-Small-Business-1.0.0](https://polyformproject.org/licenses/small-business/1.0.0/) OR [PolyForm-Noncommercial-1.0.0](https://polyformproject.org/licenses/noncommercial/1.0.0/).
Documentation: [CC-BY-NC-SA-4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).
Copyright © 2026 Caleb Cushing. Full texts live in [LICENSES](LICENSES).
Each file carries its own SPDX header. A file may use a different license.
