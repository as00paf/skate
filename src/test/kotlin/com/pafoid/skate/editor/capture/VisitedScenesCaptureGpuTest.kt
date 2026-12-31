package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.SaveOps
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

@GpuTest
class VisitedScenesCaptureGpuTest {
    @TempDir
    lateinit var dir: File

    private val keep = File("build/ecs98").apply { mkdirs() }
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterEach
    fun cleanup() = session.close()

    private fun run(op: Operation<*>, args: JsonObjectBuilder.() -> Unit = {}): OpResult.Ok {
        val result = op.invoke(session, buildJsonObject(args))
        assertTrue(result is OpResult.Ok && !result.hasErrors, "${op.id}: $result")
        return result as OpResult.Ok
    }

    private fun script(name: String, source: String): ScriptComponent {
        val path = "Assets/Scripts/$name.lua"
        File(session.projectFile.parentFile, path).apply { parentFile.mkdirs() }.writeText(source)
        return ScriptComponent(path)
    }

    private fun buildProject() {
        run(ProjectLifecycleOps.create) {
            put("name", "Ecs98")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        }
        listOf("Hub", "Level").forEach { name -> run(SceneOps.create) { put("name", name) } }
        val loader = script("Hub", "function onCreate(ctx) ctx.scene.load('Level') end")
        session.scene("Hub").addChild(GameObject("Loader").addComponent(Transform()).addComponent(loader))
        run(EntityOps.createPrimitive) {
            put("scene", "Level")
            put("type", "CUBE")
            put("name", "Box")
            put("body", "NONE")
        }
        run(MaterialOps.assign) {
            put("scene", "Level")
            put("entity", "Box")
            put("kind", "override")
        }
        run(MaterialOps.edit) {
            put("scene", "Level")
            put("entity", "Box")
            val red = buildJsonArray { listOf(1f, 0.02f, 0.02f, 1f).forEach { add(it) } }
            put("values", buildJsonObject { put("baseColor", red) })
        }
        val slide = "function onUpdate(ctx, dt) local p = ctx.entity.transform.position; p.x = p.x + 0.05 end"
        session.entity(session.scene("Level"), "Box").addComponent(script("Slide", slide))
        listOf("Hub", "Level").forEach { name -> run(SaveOps.saveScene) { put("scene", name) } }
        run(SaveOps.saveProject)
    }

    private fun boxColumns(name: String): List<Double> {
        val result = run(CaptureOps.capture) {
            put("scene", "Hub")
            put("at", "10,30")
            put("view", "0,0.5,8")
            put("width", 640)
            put("height", 360)
        }
        return result.data.jsonObject.getValue("shots").jsonArray.mapIndexed { i, shot ->
            val path = shot.jsonObject.getValue("path").jsonPrimitive.content
            val file = File(session.projectFile.parentFile, path)
            file.copyTo(File(keep, "$name-$i.png"), overwrite = true)
            redColumn(ImageIO.read(file))
        }
    }

    private fun redColumn(image: BufferedImage): Double {
        val columns = (0 until image.width).flatMap { x ->
            (0 until image.height).map { y -> image.getRGB(x, y) }.filter { c ->
                val red = c shr 16 and 255
                red > (c shr 8 and 255) + 60 && red > (c and 255) + 60
            }.map { x }
        }
        assertTrue(columns.size > 200, "only ${columns.size} red pixels")
        return columns.average()
    }

    @Test
    fun SceneCapture_TwiceThroughAScriptLoadedScene_DrawsItFromItsSavedPlaceEachTime() {
        buildProject()

        val first = boxColumns("first")
        val second = boxColumns("second")

        println("box columns: $first then $second")
        assertTrue(first[1] > first[0] + 20, "the script moves the box: $first")
        first.zip(second).forEach { (a, b) -> assertEquals(a, b, 1.0) }
    }
}
