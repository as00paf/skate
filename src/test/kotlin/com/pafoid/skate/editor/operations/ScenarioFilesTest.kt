package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.ImageCompare
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun `scenario folder is the one the asset registry and packer skip`() {
        assertEquals(AssetRegistry.SCENARIOS_DIR, ScenarioFiles.DIR)
    }

    @Test
    fun Parse_KeepsEachExpectationsLine() {
        val s = parse(sample)
        assertEquals("Ball lands", s.name)
        assertEquals("MainScene", s.scene)
        assertEquals(180, s.frames)
        assertEquals(3, s.runLine, "the scene key")
        assertEquals(5, s.inputLine)
        assertTrue(s.input.orFail().startsWith("["), "inline events stay JSON")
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
    fun Checks_FpsLow1() {
        val s = parse("""{"seconds": 5, "expect": {"fpsLow1": 30, "noErrors": false}}""")
        val checks = ScenarioChecks.evaluate(s, ScenarioOutcome(fpsLow1 = 24.0))
        assertEquals(listOf(ScenarioCheck.Status.FAIL), checks.map { it.status })
        val fast = ScenarioChecks.evaluate(s, ScenarioOutcome(fpsLow1 = 45.0))
        assertEquals(ScenarioCheck.Status.PASS, fast.first().status)
    }

    @Test
    fun Parse_Images_DefaultsToTheLastFrame_NextToTheScenario() {
        val dir = Files.createTempDirectory("scenario").toFile()
        try {
            val s = parse("{\n  \"frames\": 30,\n  \"expect\": {\n    \"images\": {}\n  }\n}", dir)
            val images = s.expect.filterIsInstance<Expectation.Images>().single()
            assertEquals(listOf(ImageShot(30, CaptureViewSpec.Game)), images.shots)
            assertEquals(4, images.line)
            assertEquals(640 to 360, images.width to images.height)
            assertEquals(ImageCompare.Options(), images.options)
            assertEquals(File(dir, "s.baselines/frame-0030.png").absoluteFile, images.baseline(images.shots.single()))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun Parse_Images_Options() {
        val text = """
            {
              "frames": 60,
              "expect": {
                "images": {
                  "at": [60, 0, 60], "camera": "Cam", "width": 320, "height": 200, "ui": false,
                  "tolerance": 4, "perceptual": 0.05, "maxDiff": 0.001,
                  "masks": [[0, 0, 100, 20]],
                  "baselines": "shots", "quality": "project"
                }
              }
            }
        """.trimIndent()
        val images = parse(text, File("base")).expect.filterIsInstance<Expectation.Images>().single()
        assertEquals(listOf(0, 60), images.shots.map { it.frame })
        assertEquals(setOf(CaptureViewSpec.Camera("Cam")), images.shots.map { it.view }.toSet())
        assertEquals(320 to 200, images.width to images.height)
        assertEquals(false, images.ui)
        val options = ImageCompare.Options(4, 0.05, 0.001, listOf(ImageCompare.Mask(0, 0, 100, 20)))
        assertEquals(options, images.options)
        assertEquals(File("base/shots").absoluteFile, images.baselines)
        assertEquals(CaptureQuality.PROJECT, images.quality)
    }

    @Test
    fun Parse_Images_Errors_NameTheLine() {
        fun error(images: String, run: String = "\"frames\": 10") = assertFailsWith<ScenarioException> {
            parse("{\n  $run,\n  \"expect\": {\n    \"images\": $images\n  }\n}")
        }.line
        assertEquals(4, error("{}", "\"seconds\": 3"), "windowed scenarios have no repeatable shots")
        assertEquals(4, error("{\"at\": [11]}"), "past the run's frames")
        assertEquals(4, error("{\"sise\": 3}"))
        assertEquals(4, error("{\"masks\": [[600, 0, 100, 10]]}"), "outside the 640 wide image")
        assertEquals(4, error("{\"maxDiff\": 2}"))
        assertEquals(4, error("{\"quality\": \"high\"}"))
        assertEquals(4, error("{\"tolerance\": 1.5}"))
        assertEquals(4, error("true"))
        assertEquals(4, error("{\"lookAt\": \"Box\"}"), "lookAt needs a position")
        assertEquals(4, error("{\"camera\": \"Cam\", \"view\": [0, 1, 2]}"))
        assertEquals(4, error("{\"view\": [0, 1]}"))
        assertEquals(4, error("{\"view\": [0, 1, 2], \"fov\": 200}"))
        assertEquals(4, error("{\"at\": [{\"frame\": 2, \"zoom\": 1}]}"))
        assertEquals(4, error("{\"at\": [{\"name\": \"2nd shot\"}]}"), "a name is a file name")
        val sameFrame = "{\"at\": [{\"frame\": 2, \"camera\": \"A\"}, {\"frame\": 2, \"camera\": \"B\"}]}"
        assertEquals(4, error(sameFrame), "two views of one frame need names: same baseline")
        assertEquals(4, error("{\"at\": [{\"frame\": 11}]}"), "past the run's frames")
    }

    @Test
    fun Parse_Images_PerShotViews_LookAtAndFree_DefaultFromTheImagesKeys() {
        val text = """
            {
              "frames": 60,
              "expect": {
                "images": {
                  "view": [0, 2, 8], "lookAt": "Player", "fov": 50,
                  "at": [
                    60,
                    {"frame": 30, "name": "ramp", "view": [4, 3, 4], "lookAt": "Ramp"},
                    {"name": "rails", "view": [-4, 2, 0], "yaw": 90, "pitch": 10},
                    {"frame": 0, "name": "cam", "camera": "ShotCam"}
                  ]
                }
              }
            }
        """.trimIndent()
        val images = parse(text, File("base")).expect.filterIsInstance<Expectation.Images>().single()
        val default = CaptureViewSpec.LookAt(Vector3f(0f, 2f, 8f), "Player", 50f)
        val expected = listOf(
            ImageShot(0, CaptureViewSpec.Camera("ShotCam"), "cam"),
            ImageShot(30, CaptureViewSpec.LookAt(Vector3f(4f, 3f, 4f), "Ramp", 60f), "ramp"),
            ImageShot(60, default),
            ImageShot(60, CaptureViewSpec.Free(Vector3f(-4f, 2f, 0f), 90f, 10f, 60f), "rails"),
        )
        assertEquals(expected, images.shots)
        val labels = listOf("images[cam]", "images[ramp]", "images[60]", "images[rails]")
        assertEquals(labels, images.shots.map { it.label })
        assertEquals("ramp.png", images.baseline(images.shots[1]).name)
        assertEquals("frame-0060.png", images.baseline(images.shots[2]).name)
        assertEquals("diff-ramp.png" to "diff-0060.png", images.shots[1].diffName to images.shots[2].diffName)
    }

    @Test
    fun Checks_Images_OnePerShot_AndAShotNotComparedFails() {
        val s = parse("""{"frames": 10, "expect": {"images": {"at": [0, 10]}, "noErrors": false}}""")
        val compared = ScenarioCheck(1, "images[0]", ScenarioCheck.Status.PASS, "matches")
        val checks = ScenarioChecks.evaluate(s, ScenarioOutcome(images = listOf(compared)))
        assertEquals(listOf("images[0]", "images[10]"), checks.map { it.label })
        assertEquals(listOf(ScenarioCheck.Status.PASS, ScenarioCheck.Status.FAIL), checks.map { it.status })
        val skipped = ScenarioChecks.evaluate(s, ScenarioOutcome(runError = "boom")).drop(1).single()
        assertEquals(ScenarioCheck.Status.SKIP, skipped.status)
    }

    @Test
    fun Parse_Clients_ErrorsNameTheLine() {
        fun error(vararg lines: String) =
            assertFailsWith<ScenarioException> { parse(lines.joinToString(",\n", "{\n", "\n}")) }
        val tooMany = error("\"frames\": 10", "\"clients\": ${NetTestHarness.MAX_CLIENTS + 1}")
        assertEquals(3, tooMany.line)
        assertTrue("'clients' must be" in tooMany.message.orEmpty(), tooMany.message)
        assertEquals(3, error("\"clients\": 2", "\"loss\": 1.5").line)
        assertEquals(3, error("\"clients\": 2", "\"latencyMs\": -1").line)
        val offline = error("\"frames\": 10", "\"latencyMs\": 40")
        assertTrue(offline.line == 3 && "need 'clients'" in offline.message.orEmpty(), offline.message)
        val windowed = error("\"seconds\": 5", "\"clients\": 1")
        assertTrue(windowed.line == 3 && "headless" in windowed.message.orEmpty(), windowed.message)
        val images = error("\"clients\": 1", "\"expect\": {\"images\": {}}")
        assertTrue("'images'" in images.message.orEmpty(), images.message)
        val alone = error("\"frames\": 10", "\"expect\": {\"passEveryPeer\": [\"TEST A\"]}")
        assertTrue("need 'clients'" in alone.message.orEmpty(), alone.message)
    }

    @Test
    fun Checks_PassEveryPeer_NamesThePeersThatNeverLoggedIt() {
        val s = parse("""{"clients": 2, "expect": {"passEveryPeer": ["TEST Lobby"]}}""")
        fun lobby(vararg logs: String) =
            ScenarioChecks.evaluate(s, ScenarioOutcome(logs = logs.map { ScenarioLog("INFO", it) }))
                .single { it.label == "passEveryPeer[0]" }
        val all = lobby("[Host] TEST Lobby: PASS", "[Client 1] TEST Lobby: PASS", "[Client 2] TEST Lobby: PASS")
        assertEquals(ScenarioCheck.Status.PASS, all.status)
        val one = lobby("[Host] TEST Lobby: PASS", "[Client 1] TEST Lobby: waiting")
        assertEquals(ScenarioCheck.Status.FAIL, one.status)
        assertTrue("Client 1, Client 2" in one.detail && "Host" !in one.detail, one.detail)
    }

    @Test
    fun Locator_HandlesEscapesAndSlashesInKeys() {
        val lines = JsonLineLocator("{\n \"a\\\"b\": [\n  1,\n  {\"Parent/Child\": \"x\\u0041\"}\n ]\n}").locate()
        assertEquals(2, lines[listOf("a\"b")])
        assertEquals(3, lines[listOf("a\"b", "0")])
        assertEquals(4, lines[listOf("a\"b", "1", "Parent/Child")])
    }
}
