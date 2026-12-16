package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwGetFramebufferSize
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT
import org.lwjgl.opengl.GL11.glClear
import org.lwjgl.opengl.GL11.glClearColor
import org.lwjgl.opengl.GL30.GL_FRAMEBUFFER
import org.lwjgl.opengl.GL30.glBindFramebuffer
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The exported game shows the same frame as editor Play. Editor Play draws the renderer's frame buffer as an
 * ImGui image; the game blits it to the window's back buffer (`GameMain.presentFrame`: [GameView.presentRect], linear
 * filter). The skate MainScene from behind the skater, game UI on, is read both ways: the luminance percentiles and
 * the pixels must match. The back buffer is cleared magenta first, so only the present decides it. Writes
 * `build/ren104/{editor,game}.png`.
 */
@GpuTest
class GamePresentContrastGpuTest {
    private val out = File("build/ren104").apply { mkdirs() }

    @Test
    fun GamePresent_ShowsTheEditorPlayFrame_WithTheSameContrast() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(W, H, "ren104", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = kotlin.io.path.createTempDirectory("skate-ren104").toFile()
        try {
            val fw = IntArray(1)
            val fh = IntArray(1)
            glfwGetFramebufferSize(window, fw, fh)
            val (width, height) = fw[0] to fh[0]
            engine.start(window, device)
            engine.resizeFrameBuffer(width, height)
            check(ProjectManager(engine).createWithShowcase(engine, engine.serializer, "Ren104", dir).isSuccess)
            val scene = engine.sceneManager.openScenes.first { it.name != BackendParityHarness.SHOWCASE }
            if (engine.sceneManager.currentScene !== scene) engine.sceneManager.switchScene(scene)

            // Editor Play: the frame buffer as drawn, game UI on, from behind the skater as in the run-lane shot
            val skater = checkNotNull(scene.findFirstByName("Skater")?.getComponent<Transform>()) { "no skater" }.translation
            val target = Vector3f(skater).add(0f, 1.2f, 0f)
            engine.renderer.capture = CaptureView(CaptureCamera.Free.lookingAt(Vector3f(skater).add(BEHIND), target, fov = 45f))
            try {
                repeat(FRAMES) { engine.update(1f / 60f) }
            } finally {
                engine.renderer.capture = null
            }
            val editor = engine.renderer.readFrame()

            // The game: the same frame buffer presented to the back buffer
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
            glClearColor(1f, 0f, 1f, 1f)
            glClear(GL_COLOR_BUFFER_BIT)
            val rect = GameView.presentRect(engine.renderer.frameBuffer.width, engine.renderer.frameBuffer.height, IntRect(0, 0, 0, 0))
            device.commandList().blit(engine.renderer.frameBuffer.target, null, dstRect = rect, filter = Filter.LINEAR)
            val game = readBackBuffer(device, width, height)
            png("editor", editor)
            png("game", game)

            val failures = ArrayList<String>()
            if (editor.width != game.width || editor.height != game.height) failures += "editor ${editor.width}x${editor.height}, game ${game.width}x${game.height}"
            val magenta = (0 until game.width * game.height).count { isMagenta(game, it) }
            if (magenta > game.width * game.height / 1000) failures += "$magenta back-buffer pixels never presented (still magenta)"

            // Contrast of the whole frame and of the 3D scene below the HUD
            for ((name, region) in listOf("frame" to intArrayOf(0, 0, width, height), "scene" to intArrayOf(0, height / 4, width / 2, height))) {
                val e = LuminanceStats.of(editor, region[0], region[1], region[2], region[3])
                val g = LuminanceStats.of(game, region[0], region[1], region[2], region[3])
                println("ren104 $name: editor $e spread ${e.spread}, game $g spread ${g.spread}")
                if (!e.matches(g, TOLERANCE)) failures += "$name contrast differs: editor $e, game $g"
                if (e.spread < MIN_SPREAD) failures += "$name: the editor frame has a luminance spread of ${e.spread} only: is the scene drawn?"
            }
            val differing = (0 until editor.width * editor.height).count { delta(editor, game, it) > TOLERANCE }
            println("ren104: $differing of ${editor.width * editor.height} pixels differ by more than $TOLERANCE")
            if (differing > editor.width * editor.height / 200) failures += "$differing pixels differ between editor and game"
            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun readBackBuffer(device: OpenGlDevice, width: Int, height: Int): CapturedFrame {
        val buffer = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
        device.readPixels(null, 0, IntRect(0, 0, width, height), PixelFormat.RGBA8, buffer)
        val rows = ByteArray(width * height * 4)
        buffer.get(0, rows)
        return CapturedFrame.fromBottomUp(width, height, rows)
    }

    private fun isMagenta(f: CapturedFrame, p: Int): Boolean {
        val r = f.rgba[p * 4].toInt() and 0xFF
        val g = f.rgba[p * 4 + 1].toInt() and 0xFF
        val b = f.rgba[p * 4 + 2].toInt() and 0xFF
        return r > 250 && b > 250 && g < 5
    }

    private fun delta(a: CapturedFrame, b: CapturedFrame, p: Int) =
        (0..2).maxOf { abs((a.rgba[p * 4 + it].toInt() and 0xFF) - (b.rgba[p * 4 + it].toInt() and 0xFF)) }

    private fun png(name: String, f: CapturedFrame) {
        val buffer = ByteBuffer.allocateDirect(f.rgba.size).put(f.rgba).flip() as ByteBuffer
        stbi_write_png(File(out, "$name.png").absolutePath, f.width, f.height, 4, buffer, f.width * 4)
    }

    private companion object {
        const val W = 640
        const val H = 400
        const val FRAMES = 5
        const val TOLERANCE = 2
        const val MIN_SPREAD = 30
        val BEHIND = Vector3f(0f, 2.2f, 4f)
    }
}
