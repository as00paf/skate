package com.pafoid.skate.templates

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_SAMPLES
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
import kotlin.io.path.createTempDirectory

private const val WIDTH = 1280
private const val HEIGHT = 720

/**
 * The Big Island as a new project shows it, from the start view and four others, with every pass on: sky above the
 * start view's horizon rather than a wall of peaks, and green ground rather than grey rock. Each view waits until the
 * resident terrain chunks and the shore mask are stable. Writes `build/bigisland-gpu/<view>.png`.
 */
class BigIslandScreenshotGpuTest {
    private val out = File("build/bigisland-gpu").absoluteFile.apply { mkdirs() }

    private class View(val name: String, val eye: Vector3f, val clearance: Float, val at: Vector3f)

    private fun Engine.settle(view: View) {
        val scene = sceneManager.currentScene!!
        val terrain = scene.children.first { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        repeat(2) { update(1f / 60f) }
        val ground = terrain.runtime.awaitOverview()!!.heightAt(view.eye.x, view.eye.z)
        look(Vector3f(view.eye.x, maxOf(ground, 0f) + view.clearance, view.eye.z), view.at)
        var last = emptySet<Long>()
        var stable = 0
        for (frame in 0 until 900) {
            update(1f / 60f)
            val resident = terrain.runtime.chunks.map { (it.cx.toLong() shl 32) or (it.cz.toLong() and 0xffffffffL) }.toSet()
            stable = if (resident == last) stable + 1 else 0
            last = resident
            if (stable >= 30) break
            Thread.sleep(4)
        }
        scene.children.mapNotNull { it.getComponent<OceanComponent>() }.forEach { it.runtime.awaitMask() }
        repeat(5) { update(1f / 60f) }
    }

    private fun render(views: List<View>): Map<String, ByteArray> {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_SAMPLES, 4)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 64, "big-island", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = createTempDirectory("skate-big-island-gpu").toFile()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(WIDTH, HEIGHT)
            val created = ProjectManager(engine).createProject("Island", dir, NewProjectSettings(template = BigIslandTemplate.ID))
            check(created.isSuccess) { created.exceptionOrNull()?.stackTraceToString() ?: "" }
            // Every new project gets a random seed: pinned, so the screenshots compare from run to run
            engine.random.reseed(SEED)
            engine.sceneManager.switchScene(engine.sceneManager.openScenes.first { it.name == BigIslandTemplate.SCENE_NAME })
            // The how-to-play panel covers the lower right, where the ground shares are measured: hidden
            engine.sceneManager.currentScene!!.children.first { it.name == Instructions.CANVAS }
                .getComponent<UICanvasComponent>()!!.visible = false
            return views.associate { view ->
                engine.settle(view)
                val pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4)
                device.readPixels(engine.renderer.frameBuffer.target, 0, IntRect(0, 0, WIDTH, HEIGHT), PixelFormat.RGBA8, pixels)
                val rgba = ByteArray(pixels.capacity()).also { pixels.get(it) }
                png(File(out, "${view.name}.png"), rgba)
                view.name to rgba
            }
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
            runCatching { dir.deleteRecursively() }
        }
    }

    /** GL rows run bottom first: written top first. */
    private fun png(file: File, rgba: ByteArray) {
        val flipped = ByteBuffer.allocateDirect(rgba.size)
        for (row in 0 until HEIGHT) flipped.put((HEIGHT - 1 - row) * WIDTH * 4, rgba, row * WIDTH * 4, WIDTH * 4)
        stbi_write_png(file.absolutePath, WIDTH, HEIGHT, 4, flipped, WIDTH * 4)
    }

    /** Of the pixels in the top-down rows [y0, y1) that [among] accepts, the share [test] accepts too. */
    private fun share(rgba: ByteArray, y0: Int, y1: Int, among: (Int, Int, Int) -> Boolean = { _, _, _ -> true }, test: (Int, Int, Int) -> Boolean): Double {
        var n = 0
        var total = 0
        for (y in y0 until y1) for (x in 0 until WIDTH) {
            val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            val r = rgba[o].toInt() and 0xff; val g = rgba[o + 1].toInt() and 0xff; val b = rgba[o + 2].toInt() and 0xff
            if (!among(r, g, b)) continue
            total++
            if (test(r, g, b)) n++
        }
        return if (total == 0) 0.0 else n.toDouble() / total
    }

    /** Ground share of [test] in the lower half: blue pixels (sea, sky) left out. */
    private fun ground(rgba: ByteArray, test: (Int, Int, Int) -> Boolean) = share(rgba, HEIGHT / 2, HEIGHT, land, test)

    private val sky = { r: Int, g: Int, b: Int -> b > r + 15 && b >= g && b > 120 }
    private val land = { r: Int, g: Int, b: Int -> b <= maxOf(r, g) + 10 }
    private val green = { r: Int, g: Int, b: Int -> g > r + 8 && g > b + 8 }
    private val grey = { r: Int, g: Int, b: Int -> !green(r, g, b) && maxOf(r, g, b) - minOf(r, g, b) < 14 && r in 60..200 }

    @Test
    @GpuTest
    fun BigIsland_FromItsStartViewAndAbove_ShowsSkyGreenLowlandAndMountainsInTheMiddle() {
        assumeTrue(glfwInit(), "no GLFW")
        val p = Vector3f(BigIslandTemplate.PLATEAU_X, BigIslandTemplate.PLATEAU_HEIGHT, BigIslandTemplate.PLATEAU_Z)
        val start = BigIslandTemplate.startView()
        val frames = render(listOf(
            View("start", Vector3f(start.position), start.position.y - BigIslandTemplate.PLATEAU_HEIGHT, Vector3f(p)),
            View("park-to-mountains", Vector3f(p.x + 60f, 0f, p.z + 40f), 4f, Vector3f(0f, 60f, 0f)),
            View("overview", Vector3f(0f, 0f, 2900f), 1300f, Vector3f(0f, 0f, 200f)),
            View("coast-from-sea", Vector3f(900f, 0f, 1900f), 15f, Vector3f(0f, 40f, 300f)),
            View("mountains", Vector3f(-1100f, 0f, 300f), 90f, Vector3f(0f, 120f, 0f)),
        ))
        val report = StringBuilder()
        for ((name, rgba) in frames) {
            report.appendLine("%-18s top sky %.0f%%, lower half ground %.0f%%: green %.0f%% grey %.0f%%".format(name,
                100 * share(rgba, 0, HEIGHT / 10, test = sky), 100 * share(rgba, HEIGHT / 2, HEIGHT, test = land),
                100 * ground(rgba, green), 100 * ground(rgba, grey)))
        }
        File(out, "report.txt").writeText(report.toString())
        println(report)

        val startFrame = frames.getValue("start")
        // The statistics overlay and the HUD cover part of the top rows
        assertTrue(share(startFrame, 0, HEIGHT / 10, test = sky) > 0.5, "the start view's top is not sky: peaks fill it\n$report")
        for (name in listOf("start", "overview", "park-to-mountains")) {
            val rgba = frames.getValue(name)
            assertTrue(ground(rgba, green) > 0.5, "$name: too little green ground\n$report")
            assertTrue(ground(rgba, grey) < 0.4, "$name: mostly grey ground\n$report")
        }
    }
}

private const val SEED = 20_251_205L
