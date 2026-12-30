package com.pafoid.skate.editor.scenarios

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.platform.LwjglNatives
import java.io.File
import kotlin.system.exitProcess

object ScenarioWorker {
    private val output = LoggerService()

    @JvmStatic
    fun main(args: Array<String>) {
        endWithTheEditor()
        LwjglNatives.prepare()
        val request = File(args.single()).readLines()
        exitProcess(run(File(request.first()), request.drop(1)) { output.logEngine(it) })
    }

    private fun endWithTheEditor() {
        val end = { Runtime.getRuntime().halt(1) }
        val editor = ProcessHandle.current().parent().orElse(null) ?: return end()
        editor.onExit().thenRun(end)
    }

    private fun run(project: File, paths: List<String>, write: (String) -> Unit): Int {
        val send: (ScenarioMessage) -> Unit = { write(it.toLine()) }
        val session = try {
            headlessEditorSession(project) { text, _ -> write(text) }
        } catch (e: OpFailure) {
            send(ScenarioMessage.NotOpened(e.message.orEmpty()))
            return 1
        }
        try {
            paths.forEach { path ->
                send(ScenarioMessage.Started(path))
                val result = runScenario(session, path)
                sendLogs(session, send)
                send(ScenarioMessage.Finished(path, result))
            }
        } finally {
            session.close()
        }
        return 0
    }

    private fun runScenario(session: EditorSession, path: String): OpResult =
        runCatching { ScenarioOps.run.run(session, ScenarioOps.Run(listOf(path), windowed = false)) }
            .getOrElse { OpResult.Failed(if (it is OpFailure) it.message.orEmpty() else it.toString()) }

    private fun sendLogs(session: EditorSession, send: (ScenarioMessage) -> Unit) {
        val logger = session.engine.logger
        logger.logs.toList().forEach { send(ScenarioMessage.Log(it.message, it.level, it.source)) }
        logger.clearLogs()
    }
}
