package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * The MainScene of a new showcase project, the skateboard selected (outline) and the editor grid on, plus a
 * magenta game-UI panel. A capture keeps the panel and drops grid and outline; `ui = false` drops the panel; a free
 * camera and a camera entity at the same pose draw the same frame; the frame has the requested size.
 * Writes one PNG per frame to `build/ren102`.
 */
@GpuTest
class SceneCaptureGpuTest {
    private val out = File("build/ren102").apply { mkdirs() }

    @Test
    fun Capture_DrawsTheGameViewWithUi_AndNoEditorOverlays_AtTheRequestedSize() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 64, "capture", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = kotlin.io.path.createTempDirectory("skate-ren102").toFile()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(W, H)
            check(ProjectManager(engine).createWithShowcase(engine, engine.serializer, "Ren102", dir).isSuccess)
            val scene = engine.sceneManager.openScenes.first { it.name != BackendParityHarness.SHOWCASE }
            if (engine.sceneManager.currentScene !== scene) engine.sceneManager.switchScene(scene)
            scene.addChild(uiPanel())
            scene.selectedGameObject = checkNotNull(scene.findFirstByName("Skateboard")) { "no skateboard" }
            engine.look(Vector3f(BOARD).add(EYE), BOARD)
            val gameCamera = engine.cameraManager.camera

            val editor = frame(engine, "editor", null)
            val reference = frame(engine, "no-overlays", null) { passes ->
                passes.debug.isEnabled = false
                passes.selectionOutline.isEnabled = false
            }
            val captured = frame(engine, "capture", CaptureView())
            val noUi = frame(engine, "capture-no-ui", CaptureView(ui = false))
            assertSame(gameCamera, engine.cameraManager.camera, "the capture left its camera behind")

            val failures = ArrayList<String>()
            assertEquals(W to H, captured.width to captured.height)

            // Overlays: pixels the grid and outline change in the editor frame are back to the overlay-free frame
            val overlay = (0 until W * H).filter { delta(editor, reference, it) > 24 }
            val leftover = overlay.count { delta(captured, reference, it) > 8 }
            println("capture: overlay pixels %d, still drawn in the capture %d".format(overlay.size, leftover))
            if (overlay.size < 200) failures += "the editor frame has only ${overlay.size} overlay pixels: the test scene shows no overlays"
            if (leftover > overlay.size / 50) failures += "$leftover of ${overlay.size} overlay pixels still drawn in the capture"

            // Game UI: the panel is in the capture and in the editor frame, gone with ui = false
            val panel = panelPixels()
            val magentaIn = { f: CapturedFrame -> panel.count { isMagenta(f, it) } }
            println("capture: panel %d px: magenta in capture %d, editor %d, no-ui %d".format(panel.size, magentaIn(captured), magentaIn(editor), magentaIn(noUi)))
            if (magentaIn(captured) < panel.size * 95 / 100) failures += "the capture lost the game UI: ${magentaIn(captured)} of ${panel.size} panel pixels"
            if (magentaIn(noUi) > 0) failures += "ui = false still drew ${magentaIn(noUi)} panel pixels"

            // Cameras: a free camera and a camera entity at the same pose draw the same frame, unlike the game camera
            val eye = Vector3f(BOARD).add(SIDE)
            val free = frame(engine, "free", CaptureView(CaptureCamera.Free.lookingAt(eye, BOARD, fov = 50f)))
            val cameraEntity = GameObject("CaptureCam")
                .addComponent(CameraComponent(fov = 50f, nearPlane = 0.1f, farPlane = 1000f))
                .addComponent(Transform(Vector3f(eye)).apply { lookAt(BOARD) })
            scene.addChild(cameraEntity)
            val entity = frame(engine, "entity", CaptureView(CaptureCamera.Entity(cameraEntity)))
            val freeVsGame = changed(free, captured)
            val freeVsEntity = changed(free, entity)
            println("capture: free vs game camera %d px, free vs camera entity %d px".format(freeVsGame, freeVsEntity))
            if (freeVsGame < W * H / 10) failures += "the free camera frame barely differs from the game camera's ($freeVsGame px)"
            if (freeVsEntity > W * H / 200) failures += "free camera and camera entity at one pose differ in $freeVsEntity px"

            // Size: another aspect
            engine.resizeFrameBuffer(SQUARE, SQUARE)
            val square = frame(engine, "square", CaptureView(CaptureCamera.Free.lookingAt(eye, BOARD, fov = 50f)))
            if (square.width != SQUARE || square.height != SQUARE) failures += "square capture is ${square.width} x ${square.height}"

            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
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

    /** Inset by 2 px from the panel's edges. Top-left origin. */
    private fun panelPixels(): List<Pair<Int, Int>> =
        (PANEL_Y + 2 until PANEL_Y + PANEL_H - 2).flatMap { y -> (PANEL_X + 2 until PANEL_X + PANEL_W - 2).map { x -> x to y } }

    private fun isMagenta(f: CapturedFrame, p: Pair<Int, Int>): Boolean {
        val c = f.pixel(p.first, p.second)
        val r = c ushr 24 and 0xFF
        val g = c ushr 16 and 0xFF
        val b = c ushr 8 and 0xFF
        return r > 230 && b > 230 && g < 25
    }

    private fun frame(engine: Engine, name: String, view: CaptureView?, setup: (com.pafoid.skate.engine.render.RenderPasses) -> Unit = {}): CapturedFrame {
        val passes = engine.renderer.renderGraph.getAllPasses()
        val enabled = passes.map { it.isEnabled }
        setup(engine.renderer.renderResources.renderPasses)
        engine.renderer.capture = view
        try {
            repeat(3) { engine.update(1f / 60f) }
        } finally {
            engine.renderer.capture = null
            passes.forEachIndexed { i, pass -> pass.isEnabled = enabled[i] }
        }
        return engine.renderer.readFrame().also { png(name, it) }
    }

    private fun changed(a: CapturedFrame, b: CapturedFrame) = (0 until a.width * a.height).count { delta(a, b, it) > 8 }

    private fun delta(a: CapturedFrame, b: CapturedFrame, p: Int) =
        (0..2).maxOf { abs((a.rgba[p * 4 + it].toInt() and 0xFF) - (b.rgba[p * 4 + it].toInt() and 0xFF)) }

    private fun png(name: String, f: CapturedFrame) {
        val buffer = ByteBuffer.allocateDirect(f.rgba.size).put(f.rgba).flip() as ByteBuffer
        stbi_write_png(File(out, "$name.png").absolutePath, f.width, f.height, 4, buffer, f.width * 4)
    }

    private companion object {
        const val W = 640
        const val H = 360
        const val SQUARE = 300
        const val PANEL_X = 20
        const val PANEL_Y = 20
        const val PANEL_W = 120
        const val PANEL_H = 60

        val BOARD = Vector3f(0f, 0.06f, 1f)
        val EYE = Vector3f(0.7f, 0.5f, 0.9f)
        val SIDE = Vector3f(-2.5f, 1.2f, -1.5f)
    }
}
