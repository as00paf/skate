package com.pafoid.skate.editor.scenarios

import com.pafoid.skate.editor.operations.GameBuilds
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.tools.external.CancelToken
import com.pafoid.skate.editor.tools.external.JdkProcessRunner
import com.pafoid.skate.editor.tools.external.ProcessRunner
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import java.io.File
import java.lang.management.ManagementFactory
import java.time.Duration

class ScenarioProcess(
    private val processes: ProcessRunner = JdkProcessRunner(),
    private val log: (message: String, level: LogLevel, source: String) -> Unit,
) {
    fun run(projectFile: File, paths: List<String>, cancel: CancelToken, onResult: (String, OpResult) -> Unit) {
        var left = paths
        while (left.isNotEmpty() && !cancel.isCancelled) left = runOnce(projectFile, left, cancel, onResult)
    }

    private fun runOnce(
        projectFile: File,
        paths: List<String>,
        cancel: CancelToken,
        onResult: (String, OpResult) -> Unit,
    ): List<String> {
        val attempt = Attempt(paths, onResult)
        val request = File.createTempFile("skate-tests-", ".txt")
        val end = try {
            request.writeText((listOf(projectFile.path) + paths).joinToString("\n"))
            processes.run(command(request), timeout = NO_TIMEOUT, cancel = cancel, onLine = attempt::read)
        } finally {
            request.delete()
        }
        return if (end.cancelled) emptyList() else attempt.leftAfter(end.exitCode)
    }

    private inner class Attempt(private val paths: List<String>, private val onResult: (String, OpResult) -> Unit) {
        private val pending = LinkedHashSet(paths)
        private val output = ArrayDeque<String>()
        private var current: String? = null
        private var notOpened: String? = null

        fun read(line: String) {
            when (val message = ScenarioMessage.parse(line)) {
                is ScenarioMessage.Started -> current = message.path
                is ScenarioMessage.Log -> log(message.message, message.level, message.source)
                is ScenarioMessage.NotOpened -> notOpened = message.reason
                is ScenarioMessage.Finished -> {
                    current = null
                    if (pending.remove(message.path)) onResult(message.path, message.result)
                }
                null -> {
                    output.addLast(line)
                    if (output.size > MAX_OUTPUT_LINES) output.removeFirst()
                }
            }
        }

        fun leftAfter(exitCode: Int): List<String> {
            val crashed = current
            val failed = when {
                crashed != null -> listOf(crashed)
                pending.size == paths.size -> pending.toList()
                else -> emptyList()
            }
            val reason = notOpened
                ?: (listOf("The test process ended with code $exitCode") + output).joinToString("\n")
            failed.forEach { onResult(it, OpResult.Failed(reason)) }
            return pending.filterNot { it in failed }
        }
    }

    private fun command(request: File): List<String> {
        val options = ManagementFactory.getRuntimeMXBean().inputArguments
            .filter { it.startsWith("-Xmx") || it.startsWith("-Dskate.") }
        return listOf(GameBuilds.currentJava().path) + options +
            listOf("-cp", System.getProperty("java.class.path"), ScenarioWorker::class.java.name, request.path)
    }

    private companion object {
        val NO_TIMEOUT: Duration = Duration.ofDays(1)
        const val MAX_OUTPUT_LINES = 20
    }
}
