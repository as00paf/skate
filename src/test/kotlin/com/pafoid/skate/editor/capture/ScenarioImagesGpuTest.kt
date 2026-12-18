package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenarioImages
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * CLI-19 acceptance on the real [GlRenderHost]: a lit cube with a material override, seen from a camera entity. Its
 * scenario's `expect.images` baselines are written once, then the unchanged scene passes three runs in a row at the
 * strict defaults (tolerance 2, maxDiff 0); a change of the cube's base colour fails with a diff image and a compare
 * sheet. A named shot from a free camera looking at the cube (CLI-30) holds against its own baseline the same way.
 * Images stay in `build/cli19`.
 */
@GpuTest
class ScenarioImagesGpuTest {
    private val keep = File("build/cli19").apply { mkdirs() }

    @Test
    fun UnchangedScenePassesThreeRuns_AndAMaterialColourChangeFailsWithADiff() {
        val dir = createTempDirectory("skate-cli19").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            ok(ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli19")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            }))
            val scene = session.scenes.single()
            val cam = GameObject("Cam").addComponent(CameraComponent()).addComponent(Transform(Vector3f(0f, 1f, 5f)))
            scene.addChild(cam)
            ok(EntityOps.createPrimitive.invoke(session, buildJsonObject {
                put("scene", scene.name); put("type", "CUBE"); put("name", "Box")
            }))
            ok(MaterialOps.assign.invoke(session, buildJsonObject {
                put("scene", scene.name); put("entity", "Box"); put("kind", "override")
            }))
            colour(session, scene.name, 0.2f, 0.6f, 0.9f)

            val projectDir = session.projectFile.parentFile
            File(projectDir, "Scenarios/box.scenario.json").apply {
                parentFile.mkdirs()
                val aimed = """{"frame": 3, "name": "aimed", "view": [3, 2, 3], "lookAt": "Box", "fov": 50}"""
                val images = """{"at": [0, 3, $aimed], "camera": "Cam", "width": 320, "height": 180}"""
                writeText("""{"frames": 3, "expect": {"images": $images}}""")
            }

            val updated = ok(ScenarioOps.run.invoke(session, buildJsonObject { put("updateBaselines", true) }))
            assertFalse(updated.hasErrors, "${updated.data}")
            val baseline = File(projectDir, "Scenarios/box.baselines/frame-0003.png")
            assertTrue(baseline.isFile)
            baseline.copyTo(File(keep, "baseline.png"), overwrite = true)
            assertTrue(File(projectDir, "Scenarios/box.baselines/aimed.png").isFile, "the look-at shot's own baseline")

            repeat(3) { i ->
                val again = ok(ScenarioOps.run.invoke(session, buildJsonObject {}))
                assertFalse(again.hasErrors, "run ${i + 1} of the unchanged scene: ${again.data}")
                assertEquals("pass", status(again, "images[aimed]"), "the look-at shot matches its baseline")
            }

            colour(session, scene.name, 0.9f, 0.2f, 0.2f)
            val changed = ok(ScenarioOps.run.invoke(session, buildJsonObject {}))
            assertTrue(changed.hasErrors, "a base colour change fails")
            val shot = checks(changed).getValue("images[3]")
            assertEquals("fail", status(changed, "images[aimed]"), "the look-at shot sees the cube")
            assertEquals("fail", shot.getValue("status").jsonPrimitive.content)
            val detail = shot.getValue("detail").jsonPrimitive.content
            val differ = Regex("""(\d+) of (\d+) pixels differ""").find(detail)!!.groupValues
            assertTrue(differ[1].toInt() > differ[2].toInt() / 100, "the cube covers more than 1% of the shot: $detail")
            val diff = File(projectDir, Regex("""diff (\S+\.png)""").find(detail)!!.groupValues[1])
            assertTrue(diff.isFile, detail)
            diff.copyTo(File(keep, "diff.png"), overwrite = true)
            val sheet = changed.attachments.single().file
            assertEquals(ScenarioImages.SHEET, sheet.name)
            sheet.copyTo(File(keep, "compare.png"), overwrite = true)
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun colour(session: EditorSession, scene: String, r: Float, g: Float, b: Float) {
        ok(MaterialOps.edit.invoke(session, buildJsonObject {
            put("scene", scene)
            put("entity", "Box")
            put("values", buildJsonObject { put("baseColor", buildJsonArray { add(r); add(g); add(b); add(1f) }) })
        }))
    }

    private fun ok(result: OpResult): OpResult.Ok {
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }

    private fun status(result: OpResult.Ok, label: String) =
        checks(result).getValue(label).getValue("status").jsonPrimitive.content

    private fun checks(result: OpResult.Ok): Map<String, JsonObject> =
        result.data.jsonObject.getValue("scenarios").jsonArray.single().jsonObject.getValue("checks").jsonArray
            .map { it.jsonObject }.associateBy { it.getValue("expect").jsonPrimitive.content }
}
