package com.pafoid.skate.editor.ui.windows.tests

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.tools.external.CancelToken
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

class ScenarioTestsTest {
    @TempDir
    lateinit var project: File

    private fun scenario(path: String) = File(project, path).also {
        it.parentFile.mkdirs()
        it.writeText("{}")
    }

    private fun report(status: String, vararg checks: Triple<Int, String, String>): JsonObject = buildJsonObject {
        putJsonArray("scenarios") {
            add(
                buildJsonObject {
                    put("name", "Fall")
                    put("mode", "headless")
                    put("status", status)
                    putJsonArray("checks") {
                        checks.forEach { (line, expect, state) ->
                            add(
                                buildJsonObject {
                                    put("line", line)
                                    put("expect", expect)
                                    put("status", state)
                                    put("detail", "$expect is $state")
                                },
                            )
                        }
                    }
                },
            )
        }
    }

    private val direct = Executor { it.run() }

    private fun eachPath(result: (String) -> OpResult) =
        { paths: List<String>, _: CancelToken, onResult: (String, OpResult) -> Unit ->
            paths.forEach { onResult(it, result(it)) }
        }

    @Test
    fun ScenarioTests_ListsTheProjectScenariosNotRunYet() {
        scenario("Scenarios/b.scenario.json")
        scenario("Scenarios/sub/a.scenario.json")
        File(project, "Scenarios/readme.txt").writeText("x")
        val tests = ScenarioTests({ project }, { _, _, _ -> }, direct)

        tests.refresh()

        val paths = listOf("Scenarios/b.scenario.json", "Scenarios/sub/a.scenario.json")
        assertEquals(paths, tests.entries.map { it.path })
        assertEquals(listOf("b", "a"), tests.entries.map { it.name })
        assertEquals(setOf(ScenarioStatus.NOT_RUN), tests.entries.map { it.status }.toSet())
    }

    @Test
    fun ScenarioTests_RunKeepsTheFailedStepOfEachScenario() {
        scenario("Scenarios/fall.scenario.json")
        scenario("Scenarios/ok.scenario.json")
        val run = { path: String ->
            if (path.endsWith("fall.scenario.json")) {
                val checks = arrayOf(Triple(4, "positions", "fail"), Triple(5, "noErrors", "pass"))
                OpResult.Ok(report("fail", *checks), hasErrors = true)
            } else {
                OpResult.Ok(report("pass", Triple(4, "positions", "pass")))
            }
        }
        val tests = ScenarioTests({ project }, eachPath(run), direct)
        tests.refresh()

        tests.runAll()

        val (fall, ok) = tests.entries
        assertEquals(ScenarioStatus.FAIL, fall.status)
        assertEquals(listOf(ScenarioCheckRow(4, "positions", "fail", "positions is fail")), fall.failedChecks)
        assertEquals(ScenarioStatus.PASS, ok.status)
        assertFalse(tests.running)
    }

    @Test
    fun ScenarioTests_AFailedOperationIsAFailedScenarioWithItsMessage() {
        scenario("Scenarios/fall.scenario.json")
        val tests = ScenarioTests({ project }, eachPath { OpResult.Failed("No scenarios") }, direct)
        tests.refresh()

        tests.runOne("Scenarios/fall.scenario.json")

        assertEquals(ScenarioStatus.FAIL, tests.entries.single().status)
        assertEquals("No scenarios", tests.entries.single().error)
    }

    @Test
    fun ScenarioTests_RunsOnTheExecutorNotOnTheCaller() {
        scenario("Scenarios/fall.scenario.json")
        val queued = mutableListOf<Runnable>()
        val tests = ScenarioTests({ project }, eachPath { OpResult.Ok(report("pass")) }, { queued += it })
        tests.refresh()

        tests.runAll()

        assertEquals(ScenarioStatus.RUNNING, tests.entries.single().status)
        assertEquals(true, tests.running)
        queued.single().run()
        assertEquals(ScenarioStatus.PASS, tests.entries.single().status)
    }

    @Test
    fun ScenarioTests_StopKeepsTheResultsSoFarAndForgetsTheOthers() {
        listOf("a", "b", "c").forEach { scenario("Scenarios/$it.scenario.json") }
        lateinit var tests: ScenarioTests
        val statuses = mutableListOf<List<ScenarioStatus>>()
        tests = ScenarioTests({ project }, { paths, cancel, onResult ->
            onResult(paths[0], OpResult.Ok(report("pass")))
            statuses += tests.entries.map { it.status }
            tests.stop()
            assertTrue(cancel.isCancelled)
            onResult(paths[1], OpResult.Failed("killed"))
        }, direct)
        tests.refresh()

        tests.runAll()

        assertEquals(listOf(ScenarioStatus.PASS, ScenarioStatus.RUNNING, ScenarioStatus.RUNNING), statuses.single())
        val stopped = listOf(ScenarioStatus.PASS, ScenarioStatus.NOT_RUN, ScenarioStatus.NOT_RUN)
        assertEquals(stopped, tests.entries.map { it.status })
        assertFalse(tests.running)
    }

    @Test
    fun ScenarioTests_AProcessThatCannotStartFailsTheScenarios() {
        scenario("Scenarios/a.scenario.json")
        val tests = ScenarioTests({ project }, { _, _, _ -> throw IOException("no java") }, direct)
        tests.refresh()

        tests.runAll()

        assertEquals("no java", tests.entries.single().error)
        assertFalse(tests.running)
    }

    @Test
    fun ScenarioResults_LatestSheetIsTheNewestCompareOfThatScenario() {
        val base = File(project, "Captures/scenarios")
        File(base, "Fall-20260101-100000").mkdirs()
        File(base, "Fall-20260101-100000/compare.png").writeText("old")
        File(base, "Fall-20260102-100000").mkdirs()
        val newer = File(base, "Fall-20260102-100000/compare.png").also { it.writeText("new") }
        newer.setLastModified(System.currentTimeMillis() + 5000)
        File(base, "Fall-Other-20260103-100000").mkdirs()
        File(base, "Fall-Other-20260103-100000/compare.png").writeText("other")

        assertEquals("Fall-20260102-100000", ScenarioResults.latestSheet(project, "Fall")?.parentFile?.name)
        assertNull(ScenarioResults.latestSheet(project, "Missing"))
    }
}
