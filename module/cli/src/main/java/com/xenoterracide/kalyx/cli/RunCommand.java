// SPDX-FileCopyrightText: Copyright © 2026 Caleb Cushing
//
// SPDX-License-Identifier: PolyForm-Small-Business-1.0.0 OR PolyForm-Noncommercial-1.0.0

package com.xenoterracide.kalyx.cli;

import picocli.CommandLine.Command;

/**
 * The run command: the grammar's root, the three shipped verbs as its subcommands.
 */
@Command(name = "run", subcommands = { LockCommand.class, BuildCommand.class, TestCommand.class })
final class RunCommand {}
