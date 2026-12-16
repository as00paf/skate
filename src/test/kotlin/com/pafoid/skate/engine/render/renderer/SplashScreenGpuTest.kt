package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertFalse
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
 * The project splash is drawn over the game's first frames, the way an exported game asks for it
 * (`Renderer.showSplash(project.splashPath, project.splashSeconds)` before its loop). The showcase project plays
 * behind it. A 2:1 image with one colour per quadrant checks the orientation; on the 16:10 frame it is letterboxed, so
 * the black bands at the top and bottom are decided by the splash alone (the scene there is sky). After its time the
 * scene shows again. The engine default splash also loads and covers the frame. Writes PNGs to `build/ren106`.
 */
@GpuTest
class SplashScreenGpuTest {
    private val out = File("build/ren106").apply { mkdirs() }

    @Test
    fun Splash_CoversTheFirstFrames_Upright_Letterboxed_ThenTheGameShows() {
        assumeTrue(glfwInit(), "no GLFW")
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(W, H, "ren106", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = kotlin.io.path.createTempDirectory("skate-ren106").toFile()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(W, H)
            check(ProjectManager(engine).createWithShowcase(engine, engine.serializer, "Ren106", dir).isSuccess)
            val scene = engine.sceneManager.openScenes.first { it.name != BackendParityHarness.SHOWCASE }
            if (engine.sceneManager.currentScene !== scene) engine.sceneManager.switchScene(scene)
            val image = File(dir, "quadrants.png").also(::writeQuadrants)
            val failures = ArrayList<String>()

            assertFalse(engine.renderer.showSplash("", 2f), "a blank packed path shows no splash")
            val game = frame(engine, "game")

            assertTrue(engine.renderer.showSplash(image.absolutePath, 5f))
            val splash = frame(engine, "splash")
            // Image area: y 40..360 of 400 (80 % of the height, centred)
            failures.expect(splash, "top-left", 0.25f, 0.3f, RED)
            failures.expect(splash, "top-right", 0.75f, 0.3f, GREEN)
            failures.expect(splash, "bottom-left", 0.25f, 0.7f, BLUE)
            failures.expect(splash, "bottom-right", 0.75f, 0.7f, WHITE)
            failures.expect(splash, "top band", 0.5f, 0.05f, BLACK)
            failures.expect(splash, "bottom band", 0.5f, 0.93f, BLACK)
            // The bar along the bottom has barely started: grey on the right
            failures.expect(splash, "progress bar", 0.9f, (H - 2f) / H, GREY)
            if (rgb(game, 0.5f, 0.05f).sum() < 60) {
                failures += "the scene's top band is black too: the band test proves nothing"
            }

            // Its time over, the game shows again
            engine.renderer.showSplash(image.absolutePath, 0.2f)
            frame(engine, "short")
            Thread.sleep(300)
            val after = frame(engine, "after")
            if (engine.renderer.renderResources.renderers.splash.isShowing) {
                failures += "the splash is still up after its time"
            }
            if (rgb(after, 0.5f, 0.05f).sum() < 60) failures += "after the splash the top band is still black"

            // The engine default splash (blank splashPath in the editor) loads and covers the frame
            assertTrue(engine.renderer.showSplash(EngineDefaults.Textures.SPLASH_SCREEN, 2f))
            val default = frame(engine, "engine-default")
            val differing = (0 until W * H).count { p ->
                (0..2).any { abs(byte(default, p, it) - byte(game, p, it)) > 8 }
            }
            if (differing < W * H / 2) failures += "the engine splash changed only $differing of ${W * H} pixels"

            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun frame(engine: Engine, name: String): CapturedFrame {
        repeat(2) { engine.update(1f / 60f) }
        return engine.renderer.readFrame().also { png(name, it) }
    }

    private fun MutableList<String>.expect(f: CapturedFrame, what: String, x: Float, y: Float, want: IntArray) {
        val got = rgb(f, x, y)
        if ((0..2).any { abs(got[it] - want[it]) > TOLERANCE }) {
            this += "$what at ($x, $y): ${got.toList()}, expected ${want.toList()}"
        }
    }

    /** Top-down coordinates, 0..1. */
    private fun rgb(f: CapturedFrame, x: Float, y: Float): IntArray {
        val p = (y * f.height).toInt().coerceIn(0, f.height - 1) * f.width +
            (x * f.width).toInt().coerceIn(0, f.width - 1)
        return IntArray(3) { byte(f, p, it) }
    }

    private fun byte(f: CapturedFrame, p: Int, c: Int) = f.rgba[p * 4 + c].toInt() and 0xFF

    /** 64x32, rows top first: red | green over blue | white. */
    private fun writeQuadrants(file: File) {
        val w = 64
        val h = 32
        val pixels = ByteBuffer.allocateDirect(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val c = when {
                y < h / 2 && x < w / 2 -> RED
                y < h / 2 -> GREEN
                x < w / 2 -> BLUE
                else -> WHITE
            }
            pixels.put(c[0].toByte()).put(c[1].toByte()).put(c[2].toByte()).put(-1)
        }
        pixels.flip()
        check(stbi_write_png(file.absolutePath, w, h, 4, pixels, w * 4)) { "could not write $file" }
    }

    private fun png(name: String, f: CapturedFrame) {
        val buffer = ByteBuffer.allocateDirect(f.rgba.size).put(f.rgba).flip() as ByteBuffer
        stbi_write_png(File(out, "$name.png").absolutePath, f.width, f.height, 4, buffer, f.width * 4)
    }

    private companion object {
        const val W = 640
        const val H = 400
        const val TOLERANCE = 6
        val RED = intArrayOf(255, 0, 0)
        val GREEN = intArrayOf(0, 255, 0)
        val BLUE = intArrayOf(0, 0, 255)
        val WHITE = intArrayOf(255, 255, 255)
        val BLACK = intArrayOf(0, 0, 0)

        /** `vec4(0.2)` in an RGBA8 target. */
        val GREY = intArrayOf(51, 51, 51)
    }
}
