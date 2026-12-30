package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ScenarioImagesTest {
    private val dir = createTempDirectory("skate-scenario-images").toFile()

    private class FakeHost : RenderHost {
        var colour = 0x406080
        var patch: Int? = null

        val viewColours = HashMap<CaptureViewSpec, Int>()
        val requests = ArrayList<CaptureRequest>()

        override fun capture(request: CaptureRequest): CaptureOutcome {
            requests += request
            val w = request.width
            val h = request.height
            val rgba = ByteArray(w * h * CapturedFrame.BYTES_PER_PIXEL)
            val colour = viewColours[request.view] ?: colour
            for (y in 0 until h) for (x in 0 until w) {
                val rgb = patch?.takeIf { x < 4 && y < 4 } ?: colour
                val i = (y * w + x) * CapturedFrame.BYTES_PER_PIXEL
                rgba[i] = (rgb shr 16).toByte()
                rgba[i + 1] = (rgb shr 8).toByte()
                rgba[i + 2] = rgb.toByte()
                rgba[i + 3] = -1
            }
            val frame = CapturedFrame(w, h, rgba)
            val shots = request.shots.mapIndexed { i, f ->
                CaptureOutcome.Shot(f, request.shotFile(i, f).also { CaptureImages.writePng(frame, it) })
            }
            val run = ScenePlayer.Run(request.lastFrame, 1.0, emptyList())
            return CaptureOutcome(shots, null, run, emptyList(), emptyList())
        }

        override fun close() = Unit
    }

    private val host = FakeHost()
    private val session = emptyHeadlessEditorSession({ host }) { _, _ -> }
    private val projectDir: File

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Looks")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
        projectDir = session.projectFile.parentFile
        File(projectDir, "Scenarios/look.scenario.json").apply {
            parentFile.mkdirs()
            val images = """{"at": [0, 2], "width": 32, "height": 16}"""
            writeText("{\n  \"frames\": 2,\n  \"expect\": {\n    \"images\": $images\n  }\n}")
        }
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun run(update: Boolean = false, scenarios: String? = null): OpResult.Ok {
        val result = ScenarioOps.run.invoke(session, buildJsonObject {
            if (update) put("updateBaselines", true)
            scenarios?.let { put("scenarios", it) }
        })
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }

    private fun checks(result: OpResult.Ok): Map<String, JsonObject> =
        result.data.jsonObject.getValue("scenarios").jsonArray.single().jsonObject.getValue("checks").jsonArray
            .map { it.jsonObject }.associateBy { it.getValue("expect").jsonPrimitive.content }

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content

    @Test
    fun Baselines_MissingThenWritten_ThenThreeRunsPass_ThenAColourChangeFailsWithADiff() {
        val missing = run(scenarios = "Scenarios/look.scenario.json")
        assertTrue(missing.hasErrors)
        val first = checks(missing).getValue("images[0]")
        assertEquals("fail", first.str("status"))
        assertEquals(4, first.getValue("line").jsonPrimitive.int)
        assertTrue("--update-baselines" in first.str("detail"), first.str("detail"))
        val request = host.requests.last()
        assertEquals(listOf(0, 2), request.shots)
        assertEquals(32 to 16, request.width to request.height)

        val updated = run(update = true)
        assertFalse(updated.hasErrors, "${updated.data}")
        val baseline = File(projectDir, "Scenarios/look.baselines/frame-0002.png")
        assertTrue(baseline.isFile)
        assertTrue("baseline written" in checks(updated).getValue("images[2]").str("detail"))

        repeat(3) { i ->
            val again = run()
            assertFalse(again.hasErrors, "run ${i + 1}: ${again.data}")
            assertTrue(again.attachments.isEmpty(), "no sheet when every shot matches")
            assertTrue("0 of 512 pixels differ" in checks(again).getValue("images[0]").str("detail"))
        }

        host.patch = 0xFF2020
        val changed = run()
        assertTrue(changed.hasErrors)
        val shot = checks(changed).getValue("images[2]")
        assertEquals("fail", shot.str("status"))
        assertTrue("16 of 512 pixels differ" in shot.str("detail"), shot.str("detail"))
        val diffPath = Regex("""diff (\S+\.png)""").find(shot.str("detail")).orFail().groupValues[1].removeSuffix(",")
        val diff = ImageIO.read(File(projectDir, diffPath))
        assertEquals(0xFF0000, diff.getRGB(0, 0) and 0xFFFFFF, "the changed corner is red")
        assertTrue((diff.getRGB(10, 10) and 0xFFFFFF) != 0xFF0000)
        val sheet = changed.attachments.single().file
        assertEquals(ScenarioImages.SHEET, sheet.name)
        assertTrue(sheet.isFile)
        val error = changed.data.jsonObject.getValue("errors").jsonArray.first().jsonObject
        assertEquals("Scenarios/look.scenario.json", error.str("path"))
        assertTrue(error.str("message").startsWith("images[0]:"), error.str("message"))
        host.patch = null
    }

    @Test
    fun NamedShots_OneCapturePerView_EachAgainstItsOwnBaseline() {
        val file = File(projectDir, "Scenarios/areas.scenario.json")
        val shots = """[2, {"name": "ramp", "view": [4, 3, 4], "lookAt": "Ramp", "fov": 50},
            {"frame": 1, "name": "rails", "view": [-4, 2, 0], "lookAt": "Rails"}]"""
        val ramp = CaptureViewSpec.LookAt(Vector3f(4f, 3f, 4f), "Ramp", 50f)
        val rails = CaptureViewSpec.LookAt(Vector3f(-4f, 2f, 0f), "Rails", 60f)
        listOf("Ramp", "Rails").forEach { name ->
            val made = EntityOps.create.invoke(session, buildJsonObject {
                put("scene", session.scenes.single().name)
                put("name", name)
            })
            assertTrue(made is OpResult.Ok, "$made")
        }
        try {
            file.writeText("""{"frames": 2, "expect": {"images": {"at": $shots, "width": 32, "height": 16}}}""")
            val before = host.requests.size
            val updated = run(update = true, scenarios = "Scenarios/areas.scenario.json")
            assertFalse(updated.hasErrors, "${updated.data}")
            val requests = host.requests.drop(before)
            assertEquals(
                setOf(CaptureViewSpec.Game to listOf(2), rails to listOf(1), ramp to listOf(2)),
                requests.map { it.view to it.shots }.toSet(),
                "one capture per view",
            )
            assertEquals(3, requests.map { it.outDir }.distinct().size, "each view in its own folder")
            val baselines = File(projectDir, "Scenarios/areas.baselines")
            assertEquals(setOf("frame-0002.png", "ramp.png", "rails.png"), baselines.list().orFail().toSet())
            assertEquals(setOf("images[2]", "images[ramp]", "images[rails]"), checks(updated).keys - "noErrors")

            assertFalse(run(scenarios = "Scenarios/areas.scenario.json").hasErrors, "unchanged views match")

            host.viewColours[ramp] = 0x20FF20
            val changed = run(scenarios = "Scenarios/areas.scenario.json")
            val byLabel = checks(changed).mapValues { it.value.str("status") } - "noErrors"
            assertEquals(mapOf("images[2]" to "pass", "images[ramp]" to "fail", "images[rails]" to "pass"), byLabel)
            assertTrue("diff-ramp.png" in checks(changed).getValue("images[ramp]").str("detail"))
        } finally {
            host.viewColours.clear()
            file.delete()
        }
    }

    @Test
    fun ASessionThatCannotCapture_SkipsTheImages_AndStillFailsTheOtherChecks() {
        val good = File(projectDir, "Scenarios/skip.scenario.json")
        val bad = File(projectDir, "Scenarios/skip-bad.scenario.json")
        good.writeText("""{"frames": 1, "expect": {"images": {}}}""")
        bad.writeText("""{"frames": 1, "expect": {"images": {}, "pass": ["never logged"]}}""")
        val editor = EditorSession(session.engine, session.projects, session.undoRedo)
        try {
            fun status(file: File): Pair<String, String?> {
                val result = ScenarioOps.run.invoke(editor, buildJsonObject { put("scenarios", file.path) })
                assertTrue(result is OpResult.Ok, "$result")
                val report = (result as OpResult.Ok).data.jsonObject.getValue("scenarios").jsonArray.single().jsonObject
                return report.str("status") to report["note"]?.jsonPrimitive?.content
            }
            assertEquals(ScenarioOps.SKIPPED to ScenarioImages.NO_CAPTURE, status(good))
            assertEquals(ScenarioOps.FAILED to null, status(bad))
        } finally {
            good.delete()
            bad.delete()
        }
    }

    @Test
    fun ACaptureFailure_FailsEveryShot() {
        File(projectDir, "Scenarios/nocam.scenario.json").writeText(
            """{"frames": 1, "expect": {"images": {"camera": "Nobody"}, "noErrors": false}}""",
        )
        try {
            val result = run(scenarios = "Scenarios/nocam.scenario.json")
            val shot = checks(result).getValue("images[1]")
            assertEquals("fail", shot.str("status"))
            val detail = shot.str("detail")
            assertTrue(detail.startsWith("the capture failed: Entity 'Nobody' not found"), detail)
        } finally {
            File(projectDir, "Scenarios/nocam.scenario.json").delete()
        }
    }
}
