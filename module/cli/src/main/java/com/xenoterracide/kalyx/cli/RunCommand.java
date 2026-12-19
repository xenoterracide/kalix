// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import picocli.CommandLine.Command;

/**
 * The run command: the grammar's root, with build as its shipped verb.
 */
@Command(name = "run", subcommands = { BuildCommand.class })
final class RunCommand {}
