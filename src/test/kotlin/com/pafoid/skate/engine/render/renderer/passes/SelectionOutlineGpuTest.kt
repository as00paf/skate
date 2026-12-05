package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.templates.createWithShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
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
 * REN-58: selects (then hovers) the MainScene skateboard, a root whose model has several sub-meshes (deck, trucks,
 * wheels), and renders the geometry with and without [SelectionOutlinePass] (OpenGL), close up and four times
 * farther. Checks against the pass's silhouette mask that:
 * - the outline is one band around the combined silhouette: no outline pixel inside it (REN-57 outlined each
 *   sub-mesh), and every outline pixel within the outline width of it;
 * - the band is about the configured width in pixels at both distances (outline pixels per silhouette edge pixel);
 * - the outline has the configured colour, and hover is thinner and fainter.
 * Writes `build/ren58/<view>-{off,on,mask}.png`.
 */
@GpuTest
class SelectionOutlineGpuTest {
    private val out = File("build/ren58").apply { mkdirs() }

    private class Frame(val off: ByteArray, val on: ByteArray, val mask: ByteArray)

    @Test
    fun SelectionOutline_IsOneFixedWidthSilhouette_AndHoverIsThinAndFaint() {
        assumeTrue(glfwInit(), "no GLFW")
        SelectionOutline.configure(WIDTH, 1f, 0.6f, 0.1f, hoverWidth = HOVER_WIDTH, hoverOpacity = 0.5f)
        val frames = render(
            "near-selected" to { s: Scene -> s.selectedGameObject = s.findFirstByName("Skateboard") } to NEAR,
            "far-selected" to { s: Scene -> s.selectedGameObject = s.findFirstByName("Skateboard") } to NEAR.mul(4f, Vector3f()),
            "near-hovered" to { s: Scene -> s.hoveredGameObject = s.findFirstByName("Skateboard") } to NEAR,
        )

        val failures = ArrayList<String>()
        val bands = HashMap<String, Double>()
        val meanDelta = HashMap<String, Double>()
        for ((name, frame) in frames) {
            val hover = name.endsWith("hovered")
            val channel = if (hover) 2 else 0
            val width = if (hover) HOVER_WIDTH else WIDTH
            val inside = BooleanArray(W * H) { (frame.mask[it * 4 + channel].toInt() and 0xFF) > 127 }
            val edge = (0 until W * H).count { p -> inside[p] && neighbours(p).any { !inside[it] } }
            val changed = (0 until W * H).filter { delta(frame.off, frame.on, it) > 8 }
            val insideCount = changed.count { inside[it] }
            val far = changed.count { !near(inside, it, width + 1.5f) }
            val band = changed.size.toDouble() / edge
            bands[name] = band
            meanDelta[name] = changed.map { delta(frame.off, frame.on, it).toDouble() }.average()
            val orange = changed.count { p ->
                val (r, g, b) = rgb(frame.on, p)
                r > g && g > b
            }
            println("REN-58 %-14s silhouette edge %d px, outline %d px (%.2f per edge px), inside %d, too far %d, orange %d, mean delta %.1f"
                .format(name, edge, changed.size, band, insideCount, far, orange, meanDelta[name]))
            if (edge < 50) failures += "$name: no silhouette in the mask ($edge edge px)"
            if (insideCount > 0) failures += "$name: $insideCount outline pixels inside the silhouette"
            if (far > 0) failures += "$name: $far outline pixels farther than ${width + 1.5f} px from the silhouette"
            if (band < 0.5 * width || band > 1.6 * width) failures += "$name: band of %.2f px for a %.1f px outline".format(band, width)
            if (!hover && orange < 0.9 * changed.size) failures += "$name: only $orange of ${changed.size} outline pixels are orange"
        }
        val ratio = bands.getValue("far-selected") / bands.getValue("near-selected")
        if (abs(ratio - 1.0) > 0.35) failures += "outline width changes with distance: near %.2f, far %.2f px".format(bands["near-selected"], bands["far-selected"])
        if (bands.getValue("near-hovered") >= bands.getValue("near-selected")) failures += "hover outline is not thinner"
        if (meanDelta.getValue("near-hovered") >= meanDelta.getValue("near-selected")) failures += "hover outline is not fainter"
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** Renders each view (its selection set up, the camera at the eye offset from the board) without and with the pass. */
    private fun render(vararg views: Pair<Pair<String, (Scene) -> Unit>, Vector3f>): Map<String, Frame> {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        val window = glfwCreateWindow(64, 64, "ren58", 0, 0)
        check(window != 0L) { "no window" }
        glfwMakeContextCurrent(window)
        val device = OpenGlDevice.create()
        val engine = Engine()
        val dir = kotlin.io.path.createTempDirectory("skate-ren58").toFile()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(W, H)
            check(ProjectManager(engine).createWithShowcase(engine, engine.serializer, "Ren58", dir).isSuccess)
            val scene = engine.sceneManager.openScenes.first { it.name != BackendParityHarness.SHOWCASE }
            if (engine.sceneManager.currentScene !== scene) engine.sceneManager.switchScene(scene)
            val pass = engine.renderer.renderResources.renderPasses.selectionOutline
            return views.associate { (view, eye) ->
                val (name, select) = view
                scene.selectedGameObject = null
                scene.hoveredGameObject = null
                select(scene)
                engine.look(Vector3f(BOARD).add(eye), BOARD)
                val off = frame(engine, device) { it == "GeometryPass" }
                val on = frame(engine, device) { it == "GeometryPass" || it == pass.name }
                assertTrue(pass.drewLastFrame, "$name: the outline pass drew nothing")
                val mask = read(device, checkNotNull(pass.maskTarget))
                png("$name-off", off); png("$name-on", on); png("$name-mask", mask)
                name to Frame(off, on, mask)
            }
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun frame(engine: Engine, device: RhiDevice, passes: (String) -> Boolean): ByteArray {
        engine.renderer.renderGraph.getAllPasses().forEach { it.isEnabled = passes(it.name) }
        repeat(3) { engine.update(1f / 60f) }
        return read(device, engine.renderer.frameBuffer.target)
    }

    private fun read(device: RhiDevice, target: com.pafoid.skate.engine.render.rhi.RhiRenderTarget): ByteArray {
        assertEquals(W, target.width)
        val pixels = ByteBuffer.allocateDirect(W * H * 4)
        device.readPixels(target, 0, IntRect(0, 0, W, H), PixelFormat.RGBA8, pixels)
        return ByteArray(pixels.capacity()).also { pixels.get(it) }
    }

    private fun rgb(img: ByteArray, p: Int) = Triple(img[p * 4].toInt() and 0xFF, img[p * 4 + 1].toInt() and 0xFF, img[p * 4 + 2].toInt() and 0xFF)

    private fun delta(a: ByteArray, b: ByteArray, p: Int) = (0..2).maxOf { abs((a[p * 4 + it].toInt() and 0xFF) - (b[p * 4 + it].toInt() and 0xFF)) }

    private fun neighbours(p: Int): List<Int> {
        val x = p % W
        val y = p / W
        return listOfNotNull(
            (p - 1).takeIf { x > 0 }, (p + 1).takeIf { x < W - 1 }, (p - W).takeIf { y > 0 }, (p + W).takeIf { y < H - 1 },
        )
    }

    /** Whether a silhouette pixel lies within [radius] pixels of pixel [p]. */
    private fun near(inside: BooleanArray, p: Int, radius: Float): Boolean {
        val r = kotlin.math.ceil(radius).toInt()
        val x0 = p % W
        val y0 = p / W
        for (dy in -r..r) for (dx in -r..r) {
            val x = x0 + dx
            val y = y0 + dy
            if (x in 0 until W && y in 0 until H && dx * dx + dy * dy <= radius * radius && inside[y * W + x]) return true
        }
        return false
    }

    /** Saves GL-order rows (bottom first) as an upright PNG. */
    private fun png(name: String, rgba: ByteArray) {
        val flipped = ByteBuffer.allocateDirect(rgba.size)
        for (row in 0 until H) flipped.put((H - 1 - row) * W * 4, rgba, row * W * 4, W * 4)
        stbi_write_png(File(out, "$name.png").absolutePath, W, H, 4, flipped, W * 4)
    }

    private companion object {
        const val W = 1280
        const val H = 720
        const val WIDTH = 3f
        const val HOVER_WIDTH = 1.5f

        /** Where Skateboard puts the MainScene board by default, and the close-up eye offset from it. */
        val BOARD = Vector3f(0f, 0.06f, 1f)
        val NEAR = Vector3f(0.7f, 0.5f, 0.9f)
    }
}
