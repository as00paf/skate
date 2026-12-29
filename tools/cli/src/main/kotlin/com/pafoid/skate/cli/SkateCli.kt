package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.StandardStreams
import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.platform.LwjglNatives
import java.io.File
import java.io.PrintStream
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val stdout = PrintStream(System.out, true, StandardStreams.charsetOf("stdout"))
    val out: (String) -> Unit = { stdout.println(it) }
    System.setErr(PrintStream(System.err, true, StandardStreams.charsetOf("stderr")))
    System.setOut(System.err)
    LwjglNatives.prepare()
    exitProcess(runCli(args.toList(), OperationRunner(out = out), out))
}

fun runCli(args: List<String>, runner: OperationRunner = OperationRunner(), out: (String) -> Unit = ::println): Int {
    val command = try {
        CliArguments.parse(args)
    } catch (e: CliParseException) {
        System.err.println("skate: ${e.message}\n\n${CliArguments.usage}")
        return 2
    }
    return when (command) {
        CliCommand.Help -> 0.also { out(CliArguments.usage) }
        is CliCommand.CommandHelp -> 0.also { out(command.text) }
        CliCommand.Version -> 0.also { out(BuildConfig.ENGINE_VERSION) }
        is CliCommand.Validate -> runner.validate(command.project)
        is CliCommand.Ops -> runner.list(command.area, command.grep)
        is CliCommand.Op -> runner.run(command.id, command.project, command.args, command.dryRun)
        is CliCommand.Batch -> runner.batch(command.project, File(command.file), command.dryRun)
        else -> runner.call(command.operationCall() ?: error("no operation for $command"))
    }
}
