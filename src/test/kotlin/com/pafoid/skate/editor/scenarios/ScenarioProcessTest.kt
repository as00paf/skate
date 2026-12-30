package com.pafoid.skate.editor.scenarios

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.tools.external.CancelToken
import com.pafoid.skate.editor.tools.external.ProcessResult
import com.pafoid.skate.editor.tools.external.ProcessRunner
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import java.time.Duration

class ScenarioProcessTest {
    private class Worker(
        private val play: (paths: List<String>, cancel: CancelToken, line: (String) -> Unit) -> Int,
    ) : ProcessRunner {
        val requests = mutableListOf<List<String>>()

        override fun run(
            command: List<String>,
            workingDir: File?,
            timeout: Duration,
            cancel: CancelToken,
            onLine: (String) -> Unit,
        ): ProcessResult {
            val paths = File(command.last()).readLines().drop(1)
            requests += paths
            val exit = play(paths, cancel, onLine)
            return ProcessResult(exit, emptyList(), cancelled = cancel.isCancelled)
        }
    }

    private val passed = OpResult.Ok(buildJsonObject { put("name", "Été \"1\"") })
    private val logged = mutableListOf<String>()

    private fun run(
        worker: Worker,
        cancel: CancelToken = CancelToken(),
        paths: List<String> = listOf("a", "bé", "c"),
    ): Map<String, OpResult> {
        val results = LinkedHashMap<String, OpResult>()
        ScenarioProcess(worker) { message, _, _ -> logged += message }
            .run(File("Game.skateproject"), paths, cancel) { path, result -> results[path] = result }
        return results
    }

    private fun play(path: String, line: (String) -> Unit) {
        line(ScenarioMessage.Started(path).toLine())
        line(ScenarioMessage.Finished(path, passed).toLine())
    }

    @Test
    fun ScenarioProcess_ACrashFailsItsScenarioAndTheOthersStillRun() {
        val worker = Worker { paths, _, line ->
            paths.forEach { path ->
                if (path == "bé") {
                    line(ScenarioMessage.Started(path).toLine())
                    line("# SIGSEGV")
                    return@Worker 134
                }
                play(path, line)
            }
            0
        }

        val results = run(worker)

        val crash = OpResult.Failed("The test process ended with code 134\n# SIGSEGV")
        assertEquals(mapOf("a" to passed, "bé" to crash, "c" to passed), results)
        assertEquals(listOf(listOf("a", "bé", "c"), listOf("c")), worker.requests)
    }

    @Test
    fun ScenarioProcess_AProjectThatDoesNotOpenFailsEveryScenarioOnce() {
        val worker = Worker { _, _, line ->
            line(ScenarioMessage.NotOpened("Not a project").toLine())
            1
        }

        val results = run(worker)

        assertEquals(setOf<OpResult>(OpResult.Failed("Not a project")), results.values.toSet())
        assertEquals(3, results.size)
        assertEquals(1, worker.requests.size)
    }

    @Test
    fun ScenarioProcess_AStoppedRunReportsNoFailureAndStartsNoOtherProcess() {
        val worker = Worker { paths, cancel, line ->
            play(paths.first(), line)
            line(ScenarioMessage.Started(paths[1]).toLine())
            cancel.cancel()
            1
        }

        assertEquals(setOf("a"), run(worker).keys)
        assertEquals(1, worker.requests.size)
    }
}
