package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.CodeOps
import com.pafoid.skate.editor.operations.ComponentOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Color
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

private const val PAINT_GAME = """package capturedgame

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component
import com.pafoid.skate.engine.ui.UIImageComponent
import kotlinx.serialization.Serializable

@Serializable
class CapturedPaint(var red: Float = 1f) : Component()

class PaintSystem : System() {
    private val painted = query(CapturedPaint::class, UIImageComponent::class)

    override fun update(dt: Float) = painted.forEach { entity ->
        val paint = entity.getComponent<CapturedPaint>() ?: return@forEach
        entity.getComponent<UIImageComponent>()?.tint?.set(paint.red, 0f, 0f, 1f)
        BOOM
    }
}

object PaintGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { CapturedPaint() }
    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(PaintSystem())
}
"""

@GpuTest
class CaptureProjectCodeGpuTest {
    @Test
    fun Capture_AndRecord_ShowWhatAComponentFromCodeDoes_AndReportItsErrors() {
        val dir = createTempDirectory("skate-cli93").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli93")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            build(session, PAINT_GAME.replace("BOOM", ""))
            session.scenes.single().addChild(bluePanel())
            val painted = ComponentOps.add.invoke(session, buildJsonObject {
                put("scene", session.scenes.single().name)
                put("entity", "Canvas/Panel")
                put("type", "CapturedPaint")
            })
            assertTrue(painted is OpResult.Ok, "$painted")

            repeat(2) {
                val shot = ok(CaptureOps.capture.invoke(session, size(frames = 2)))
                assertFalse(shot.hasErrors, "${shot.data}")
                assertEquals(Color.RED, panelColor(shot.attachments.single().file))
            }
            val clip = ok(CaptureOps.record.invoke(session, size(frames = 2, "format" to "frames")))
            val folder = clip.data.jsonObject["frames"].orFail().jsonObject["folder"].orFail().jsonPrimitive.content
            val frames = File(session.projectFile.parentFile, folder).listFiles().orFail().sortedBy { it.name }
            assertEquals(Color.RED, panelColor(frames.last()))

            build(session, PAINT_GAME.replace("BOOM", "error(\"paint ran out\")"))
            val failed = ok(CaptureOps.capture.invoke(session, size(frames = 2)))
            val errors = failed.data.jsonObject["errors"].orFail().jsonArray.map { it.jsonPrimitive.content }
            assertTrue(failed.hasErrors, "$errors")
            assertTrue("Code/Game.kt" in errors.single() && "paint ran out" in errors.single(), "$errors")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun build(session: EditorSession, code: String) {
        File(session.projectFile.parentFile, "Code/Game.kt").apply { parentFile.mkdirs() }.writeText(code)
        val built = ok(CodeOps.build.invoke(session, JsonObject(emptyMap())))
        assertFalse(built.hasErrors, "${built.data}")
    }

    private fun ok(result: OpResult): OpResult.Ok = result as? OpResult.Ok ?: error("$result")

    private fun size(frames: Int, vararg more: Pair<String, String>) = buildJsonObject {
        put("frames", frames)
        put("width", 160)
        put("height", 90)
        more.forEach { (key, value) -> put(key, value) }
    }

    private fun bluePanel() = GameObject("Canvas")
        .addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
        .also { canvas ->
            canvas.addChild(
                GameObject("Panel")
                    .addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, PANEL, PANEL))
                    .addComponent(UIImageComponent(tint = Vector4f(0f, 0f, 1f, 1f))),
            )
        }

    private fun panelColor(png: File) = Color(ImageIO.read(png).getRGB(PANEL.toInt() / 2, PANEL.toInt() / 2))

    private companion object {
        const val PANEL = 60f
    }
}
