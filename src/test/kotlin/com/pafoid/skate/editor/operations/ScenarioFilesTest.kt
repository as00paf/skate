package com.pafoid.skate.editor.operations

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CLI-18: scenario files read with the line of every expectation, and checked against a run's outcome. */
class ScenarioFilesTest {
    private val sample = """
        {
          "name": "Ball lands",
          "scene": "MainScene",
          "frames": 180,
          "input": [{"frame": 0, "action": "Jump", "tap": true}],
          "track": ["Level/Door"],
          "expect": {
            "positions": {
              "Ball": { "min": [null, 1.6, null], "max": [null, 2.2, null] },
              "Player": { "at": [0, 0, 5], "within": 0.5 }
            },
            "pass": ["TEST BallFalls", "TEST Door"]
          }
        }
    """.trimIndent()

    private fun parse(text: String, baseDir: File? = null) =
        ScenarioFiles.parse(text, "Scenarios/s.scenario.json", baseDir)

    @Test
    fun Parse_KeepsEachExpectationsLine() {
        val s = parse(sample)
        assertEquals("Ball lands", s.name)
        assertEquals("MainScene", s.scene)
        assertEquals(180, s.frames)
        assertEquals(3, s.runLine, "the scene key")
        assertEquals(5, s.inputLine)
        assertTrue(s.input!!.startsWith("["), "inline events stay JSON")
        val lines = s.expect.associate { it.label to it.line }
        val expected = mapOf(
            "positions.Ball" to 9, "positions.Player" to 10, "noErrors" to 7, "pass[0]" to 12, "pass[1]" to 12,
        )
        assertEquals(expected, lines)
        assertEquals(listOf("Level/Door", "Ball", "Player"), s.trackedEntities)
    }

    @Test
    fun Parse_AtWithin_IsABox_AndNullBoundsAreOpen() {
        val s = parse(sample)
        val player = s.expect.filterIsInstance<Expectation.Position>().single { it.entity == "Player" }
        assertEquals(listOf(-0.5f, -0.5f, 4.5f), player.min)
        assertEquals(listOf(0.5f, 0.5f, 5.5f), player.max)
        val ball = s.expect.filterIsInstance<Expectation.Position>().single { it.entity == "Ball" }
        assertNull(ball.min[0])
    }

    @Test
    fun Parse_NoExpect_ChecksNoErrorsOnly() {
        val s = parse("""{"frames": 10}""")
        assertEquals(listOf<Expectation>(Expectation.NoErrors(1)), s.expect)
        assertEquals(1, s.runLine)
    }

    @Test
    fun Parse_Errors_NameTheLine() {
        fun error(text: String) = assertFailsWith<ScenarioException> { parse(text) }
        assertEquals(3, error("{\n  \"frames\": 10,\n  \"frmaes\": 3\n}").line)
        assertEquals(3, error("{\n  \"frames\": 10,\n  \"seconds\": 3\n}").line, "frames or seconds, not both")
        val fps = "{\n  \"frames\": 10,\n  \"expect\": {\n    \"fpsLow1\": 30\n  }\n}"
        assertEquals(4, error(fps).line, "fpsLow1 is windowed only")
        val windowedBox = "{\n  \"seconds\": 5,\n  \"expect\": {\n    \"positions\": {\"A\": {\"min\": [0,0,0]}}\n  }}"
        assertEquals(4, error(windowedBox).line, "the game reports no positions")
        val inverted = "{\n  \"expect\": {\n    \"positions\": {\"A\": {\"min\": [1,0,0], \"max\": [0,0,0]}}\n  }\n}"
        assertEquals(3, error(inverted).line)
        assertEquals(1, error("{\"frames\": ").line, "invalid JSON")
        assertEquals(2, error("{\n  \"input\": \"missing.jsonl\"\n}").line)
    }

    @Test
    fun Parse_InputFile_IsResolvedNextToTheScenario() {
        val dir = Files.createTempDirectory("scenario").toFile()
        try {
            File(dir, "jump.jsonl").writeText("""{"frame": 0, "action": "Jump", "tap": true}""")
            val s = parse("""{"input": "jump.jsonl"}""", dir)
            assertEquals(File(dir, "jump.jsonl").absolutePath, s.input)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Checks_PassAndFail_WithTheirLines() {
        val s = parse(sample)
        val outcome = ScenarioOutcome(
            positions = mapOf("Ball" to listOf(0f, 1.9f, 0f), "Player" to listOf(0f, 0f, 7f), "Level/Door" to null),
            logs = listOf(
                ScenarioLog("INFO", "[Assets/Scripts/T.kts] TEST BallFalls: PASS"),
                ScenarioLog("INFO", "TEST Door: started"),
            ),
        )
        val checks = ScenarioChecks.evaluate(s, outcome).associateBy { it.label }
        assertEquals(ScenarioCheck.Status.PASS, checks.getValue("positions.Ball").status)
        val player = checks.getValue("positions.Player")
        assertEquals(ScenarioCheck.Status.FAIL, player.status)
        assertEquals(10, player.line)
        assertTrue(player.detail.endsWith("on z"), player.detail)
        assertEquals(ScenarioCheck.Status.PASS, checks.getValue("pass[0]").status)
        assertEquals(ScenarioCheck.Status.FAIL, checks.getValue("pass[1]").status, "started is not PASS")
        assertEquals(ScenarioCheck.Status.PASS, checks.getValue("noErrors").status)
    }

    @Test
    fun Checks_NoErrors_FailsOnErrorLogsAndFailLines() {
        val s = parse("""{"frames": 10}""")
        fun noErrors(vararg logs: ScenarioLog) =
            ScenarioChecks.evaluate(s, ScenarioOutcome(logs = logs.toList())).single().status
        assertEquals(ScenarioCheck.Status.FAIL, noErrors(ScenarioLog("ERROR", "boom")))
        assertEquals(ScenarioCheck.Status.FAIL, noErrors(ScenarioLog("INFO", "TEST Door: FAIL closed")))
        val harmless = noErrors(ScenarioLog("WARN", "slow"), ScenarioLog("INFO", "FAILSAFE armed"))
        assertEquals(ScenarioCheck.Status.PASS, harmless)
    }

    @Test
    fun Checks_RunError_FailsAtTheRunLine_AndSkipsTheRest() {
        val s = parse(sample)
        val checks = ScenarioChecks.evaluate(s, ScenarioOutcome(runError = "Script errors"))
        assertEquals(ScenarioCheck(3, "run", ScenarioCheck.Status.FAIL, "Script errors"), checks.first())
        assertTrue(checks.drop(1).all { it.status == ScenarioCheck.Status.SKIP })
    }

    @Test
    fun Checks_UnknownActions_FailAtTheInputLine() {
        val s = parse(sample)
        val input = ScenarioChecks.evaluate(s, ScenarioOutcome(unknownActions = listOf("Jmup"))).first()
        assertEquals(ScenarioCheck(5, "input", ScenarioCheck.Status.FAIL, "unknown input actions: Jmup"), input)
    }

    @Test
    fun Checks_FpsLow1_AndImagesSkipped() {
        val s = parse("""{"seconds": 5, "expect": {"fpsLow1": 30, "images": {}, "noErrors": false}}""")
        val checks = ScenarioChecks.evaluate(s, ScenarioOutcome(fpsLow1 = 24.0))
        assertEquals(listOf(ScenarioCheck.Status.FAIL, ScenarioCheck.Status.SKIP), checks.map { it.status })
        val fast = ScenarioChecks.evaluate(s, ScenarioOutcome(fpsLow1 = 45.0))
        assertEquals(ScenarioCheck.Status.PASS, fast.first().status)
    }

    @Test
    fun Locator_HandlesEscapesAndSlashesInKeys() {
        val lines = JsonLineLocator("{\n \"a\\\"b\": [\n  1,\n  {\"Parent/Child\": \"x\\u0041\"}\n ]\n}").locate()
        assertEquals(2, lines[listOf("a\"b")])
        assertEquals(3, lines[listOf("a\"b", "0")])
        assertEquals(4, lines[listOf("a\"b", "1", "Parent/Child")])
    }
}
