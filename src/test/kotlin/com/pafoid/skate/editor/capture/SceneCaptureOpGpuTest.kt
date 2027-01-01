package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.ViewportOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

@GpuTest
class SceneCaptureOpGpuTest {
    private val keep = File("build/cli9").apply { mkdirs() }

    @Test
    fun SceneCapture_WritesPngsAtTheRequestedSize_WithTheSessionsUnsavedUi() {
        val dir = createTempDirectory("skate-cli9").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli9")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            session.scenes.single().addChild(uiPanel())

            val wide = CaptureOps.capture.invoke(session, buildJsonObject { put("frames", 2); put("width", 640); put("height", 360) })
            assertTrue(wide is OpResult.Ok, "$wide")
            val wideFile = (wide as OpResult.Ok).attachments.single().file
            val image = ImageIO.read(wideFile).also { wideFile.copyTo(File(keep, "wide.png"), overwrite = true) }
            assertEquals(640 to 360, image.width to image.height)
            val inPanel = magentaShare(image)
            assertTrue(inPanel > 0.95, "the unsaved UI panel is drawn: ${"%.2f".format(inPanel)} of its pixels magenta")

            val square = CaptureOps.capture.invoke(session, buildJsonObject {
                put("at", "0,2"); put("width", 300); put("height", 300); put("ui", false)
            })
            assertTrue(square is OpResult.Ok, "$square")
            val data = (square as OpResult.Ok).data.jsonObject
            assertEquals(2, data["shots"].orFail().jsonArray.size)
            val projectDir = session.projectFile.parentFile
            val lastShot = data["shots"].orFail().jsonArray.last().jsonObject
            val shot = File(projectDir, lastShot["path"].orFail().jsonPrimitive.content)
            val squareImage = ImageIO.read(shot).also { shot.copyTo(File(keep, "square-no-ui.png"), overwrite = true) }
            assertEquals(300 to 300, squareImage.width to squareImage.height)
            assertTrue(magentaShare(squareImage) < 0.05, "ui false hides the panel")
            assertEquals("sheet.png", square.attachments.single().file.name)
            assertTrue(square.attachments.single().file.isFile)
            assertTrue(session.scenes.single().findFirstByName("CaptureCanvas") != null, "the session's scene is untouched")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    @Test
    fun SceneCapture_AspectPreview_RendersPhoneAndSuperwideRatios() {
        val dir = createTempDirectory("skate-edt208").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Edt208")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            session.scenes.single().addChild(uiPanel())

            fun shoot(aspect: String, safeArea: Boolean, name: String): BufferedImage {
                ViewportOps.setAspectPreview.invoke(
                    session, buildJsonObject { put("aspect", aspect); put("safeArea", safeArea) },
                )
                val result = CaptureOps.capture.invoke(session, buildJsonObject { put("frames", 1) })
                assertTrue(result is OpResult.Ok && !result.hasErrors, "$result")
                val file = (result as OpResult.Ok).attachments.single().file
                return ImageIO.read(file).also { file.copyTo(File(keep, name), overwrite = true) }
            }

            val phone = shoot("9:19.5", safeArea = true, "aspect-9x19.5-safe.png")
            assertEquals(332 to 720, phone.width to phone.height)
            assertTrue(magentaShare(phone, offsetY = 44) > 0.95, "the panel sits below the simulated notch")
            assertTrue(magentaShare(phone) < 0.5, "not at its unsafe place")

            val superwide = shoot("32:9", safeArea = true, "aspect-32x9.png")
            assertEquals(1280 to 360, superwide.width to superwide.height)
            assertTrue(magentaShare(superwide) > 0.95, "no notch on a non-phone ratio")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    @Test
    fun SceneCapture_ShowsTheUnsavedProjectLook_AndTheProjectsGraphicsOnlyWhenAsked() {
        val dir = createTempDirectory("skate-cli81").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli81")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val block = buildJsonObject {
                put("scene", session.scenes.single().name)
                put("type", "cube")
                put("name", "Block")
                put("halfExtents", "5,5,5")
            }
            assertTrue(EntityOps.createPrimitive.invoke(session, block) is OpResult.Ok)
            fun shoot(name: String, quality: String? = null): Double {
                val from = buildJsonObject {
                    put("frames", 2)
                    put("view", "9,12,9")
                    put("lookAt", "Block")
                    quality?.let { put("quality", it) }
                }
                val result = CaptureOps.capture.invoke(session, from)
                assertTrue(result is OpResult.Ok && !result.hasErrors, "$result")
                val file = (result as OpResult.Ok).attachments.single().file
                val image = ImageIO.read(file).also { file.copyTo(File(keep, name), overwrite = true) }
                val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
                return pixels.sumOf { Color(it).run { red + green + blue } }.toDouble() / pixels.size
            }
            val dark = buildJsonObject { putJsonObject("profile") { put("sceneExposure", 0.05) } }
            assertTrue(LookOps.setPostProcessDefaults.invoke(session, dark) is OpResult.Ok)
            val low = buildJsonObject { put("quality", "LOW") }
            assertTrue(ProjectSettingsOps.setGraphicsQuality.invoke(session, low) is OpResult.Ok)

            val first = shoot("look-dark.png")
            assertNotEquals(first, shoot("look-dark-project.png", quality = "project"), "low quality smooths no edges")
            assertEquals(first, shoot("look-dark-again.png"), "the default is the same picture again")
            session.undo()
            session.undo()
            val second = shoot("look-default.png")

            assertTrue(first < second - 50, "dark $first, default $second")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    @Test
    fun SceneCapture_PutsWhatTheScriptsLog_IntoTheSessionsLog_OncePerCapture() {
        val dir = createTempDirectory("skate-cli78").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli78")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val path = "Assets/Scripts/Talker.lua"
            File(session.projectFile.parentFile, path).apply { parentFile.mkdirs() }.writeText(
                "function onCreate(ctx) ctx.log.info('hello from the capture') end",
            )
            session.scenes.single().addChild(
                GameObject("Talker").addComponent(Transform()).addComponent(ScriptComponent(path)),
            )
            fun hellos(): Int {
                val logs = QueryOps.logs.invoke(session, buildJsonObject { put("limit", 2000) })
                return (logs as OpResult.Ok).data.jsonObject["logs"].orFail().jsonArray
                    .count { "hello from the capture" in it.jsonObject["message"].orFail().jsonPrimitive.content }
            }
            repeat(2) { earlier ->
                val shot = CaptureOps.capture.invoke(
                    session, buildJsonObject { put("frames", 2); put("width", 64); put("height", 64) },
                )
                assertTrue(shot is OpResult.Ok, "$shot")
                assertEquals(earlier + 1, hellos())
            }
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    @Test
    fun SceneRecord_WritesTheFrameSequenceAndTheSheet() {
        val dir = createTempDirectory("skate-cli10").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli10")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            session.scenes.single().addChild(uiPanel())
            val result = CaptureOps.record.invoke(session, buildJsonObject {
                put("frames", 10); put("fps", 60); put("format", "frames"); put("sheet", 4); put("width", 320); put("height", 180)
            })
            assertTrue(result is OpResult.Ok, "$result")
            val data = (result as OpResult.Ok).data.jsonObject
            val frames = data["frames"].orFail().jsonObject
            val folder = File(session.projectFile.parentFile, frames["folder"].orFail().jsonPrimitive.content)
            val files = folder.listFiles().orFail().sortedBy { it.name }
            assertEquals((0..10).map { "frame-%05d.png".format(it) }, files.map { it.name })
            val last = ImageIO.read(files.last())
            assertEquals(320 to 180, last.width to last.height)
            assertTrue(magentaShare(last) > 0.95, "the frames show the scene")
            val sheet = result.attachments.single().file
            assertEquals("sheet.png", sheet.name)
            sheet.copyTo(File(keep, "record-sheet.png"), overwrite = true)
            assertTrue(!result.hasErrors, "${data["errors"]}")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    @Test
    fun SceneCapture_DrawsTheFeatureShowcase() {
        val dir = createTempDirectory("skate-cli9-showcase").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Showcase")
                put("folder", dir.path)
                put("template", "feature-showcase")
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val result = CaptureOps.capture.invoke(session, buildJsonObject { put("at", "0,30"); put("width", 640); put("height", 360) })
            assertTrue(result is OpResult.Ok, "$result")
            val data = (result as OpResult.Ok).data.jsonObject
            val warnings = data["warnings"].orFail().jsonArray.size
            println("showcase capture: errors ${data["errors"]}, warnings $warnings, stats ${data["stats"]}")
            val projectDir = session.projectFile.parentFile
            val shots = data["shots"].orFail().jsonArray
                .map { File(projectDir, it.jsonObject["path"].orFail().jsonPrimitive.content) }
            shots.forEachIndexed { i, f -> f.copyTo(File(keep, "showcase-$i.png"), overwrite = true) }
            result.attachments.single().file.copyTo(File(keep, "showcase-sheet.png"), overwrite = true)
            val colors = ImageIO.read(shots.last()).let { image ->
                (0 until image.height step 4).flatMap { y -> (0 until image.width step 4).map { x -> image.getRGB(x, y) and 0xF0F0F0 } }.toSet().size
            }
            assertTrue(colors > 50, "the showcase frame has geometry, not one flat colour: $colors colours")
            val errors = data["errors"].orFail().jsonArray.map { it.jsonPrimitive.content }
            assertEquals(emptyList<String>(), errors, "no errors logged")
            assertTrue(!result.hasErrors)
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun uiPanel(): GameObject {
        val canvas = GameObject("CaptureCanvas").addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
        val panel = GameObject("Panel")
            .addComponent(UIElementComponent().placed(0f, 0f, PANEL_X.toFloat(), PANEL_Y.toFloat(), PANEL_W.toFloat(), PANEL_H.toFloat()))
            .addComponent(UIImageComponent(tint = Vector4f(1f, 0f, 1f, 1f)))
        canvas.addChild(panel)
        return canvas
    }

    private fun magentaShare(image: BufferedImage, offsetY: Int = 0): Double {
        var magenta = 0
        var total = 0
        val top = PANEL_Y + offsetY
        for (y in top + 2 until top + PANEL_H - 2) for (x in PANEL_X + 2 until PANEL_X + PANEL_W - 2) {
            val c = image.getRGB(x, y)
            val r = c shr 16 and 0xFF
            val g = c shr 8 and 0xFF
            val b = c and 0xFF
            if (r > 230 && b > 230 && g < 25) magenta++
            total++
        }
        return magenta.toDouble() / total
    }

    private companion object {
        const val PANEL_X = 20
        const val PANEL_Y = 20
        const val PANEL_W = 120
        const val PANEL_H = 60
    }
}
