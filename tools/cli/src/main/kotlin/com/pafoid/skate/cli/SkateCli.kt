package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.StandardStreams
import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.platform.LwjglNatives
import java.io.File
import java.io.PrintStream
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    System.setOut(PrintStream(System.out, true, StandardStreams.charsetOf("stdout")))
    System.setErr(PrintStream(System.err, true, StandardStreams.charsetOf("stderr")))
    LwjglNatives.prepare()
    exitProcess(runCli(args.toList()))
}

fun runCli(args: List<String>, runner: OperationRunner = OperationRunner()): Int {
    val command = try {
        CliArguments.parse(args)
    } catch (e: CliParseException) {
        System.err.println("skate: ${e.message}\n\n${CliArguments.usage}")
        return 2
    }
    return when (command) {
        CliCommand.Help -> 0.also { println(CliArguments.usage) }
        is CliCommand.CommandHelp -> 0.also { println(command.text) }
        CliCommand.Version -> 0.also { println(BuildConfig.ENGINE_VERSION) }
        is CliCommand.Validate -> runner.validate(command.project)
        is CliCommand.Ops -> runner.list(command.area, command.grep)
        is CliCommand.Op -> runner.run(command.id, command.project, command.args, command.dryRun)
        is CliCommand.Batch -> runner.batch(command.project, File(command.file), command.dryRun)
        else -> runner.call(command.operationCall() ?: error("no operation for $command"))
    }
}
