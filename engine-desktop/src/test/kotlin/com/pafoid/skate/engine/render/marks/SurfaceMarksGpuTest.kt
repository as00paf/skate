package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.passes.SurfaceMarksPass
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.testing.GpuTest
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_CLIENT_API
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR
import org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR
import org.lwjgl.glfw.GLFW.GLFW_FALSE
import org.lwjgl.glfw.GLFW.GLFW_NO_API
import org.lwjgl.glfw.GLFW.GLFW_VISIBLE
import org.lwjgl.glfw.GLFW.glfwCreateWindow
import org.lwjgl.glfw.GLFW.glfwDefaultWindowHints
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwMakeContextCurrent
import org.lwjgl.glfw.GLFW.glfwWindowHint
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@GpuTest
class SurfaceMarksGpuTest {
    private class View(val name: String, val passes: (String) -> Boolean, val setup: Engine.() -> Unit)

    private val points = HashMap<String, Pair<Int, Int>>()
    private var gpuMs = -1.0

    @Test
    fun Marks_OpenGl_DarkenOnlyTheSurfaceTheyLieOn() {
        assumeTrue(glfwInit(), "no GLFW")
        check("gl", render(vulkan = false))
        assertTrue(gpuMs in 0.0..MAX_GPU_MS, "$gpuMs ms for ${MarkKind.SKID.budget} segments")
    }

    @Test
    fun Marks_Vulkan_LookAsOnOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        val gl = render(vulkan = false)
        val errors = VulkanDevice.validationErrors
        val vulkan = render(vulkan = true)
        check("vulkan", vulkan)
        for (view in views.filter { it.name.endsWith(MARKED) }) {
            val diff = FrameDiff(gl.getValue(view.name), vulkan.getValue(view.name))
            println("Surface marks, Vulkan vs OpenGL, ${view.name}: ${diff.summary()}")
            assertTrue(diff.meets(FrameDiff.Tolerance(0.5, 4, 0.99)), "${view.name}: ${diff.summary()}")
        }
        assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    private val views: List<View> = buildList {
        for (suffix in listOf(BARE, MARKED)) {
            val marked = suffix == MARKED
            add(sceneView(MESHES + suffix) { meshes(marked) })
            add(sceneView(FOG + suffix) { fog(marked) })
            for (drop in listOf(ON, OVER)) add(sceneView(FAR + drop + suffix) { far(marked, drop) })
        }
        add(View(COST, { it !in OVERLAYS }) { cost() })
        add(View(SHOWN, { it !in OVERLAYS }) { shown() })
    }

    private fun sceneView(name: String, setup: Engine.() -> Unit) = View(name, { it in SCENE_PASSES }, setup)

    private fun render(vulkan: Boolean): Map<String, ByteArray> {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE)
        if (vulkan) {
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        } else {
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3)
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3)
        }
        val window = glfwCreateWindow(64, 64, "marks", 0, 0)
        check(window != 0L) { "no window" }
        if (!vulkan) glfwMakeContextCurrent(window)
        val device = if (vulkan) VulkanDevice.create() else OpenGlDevice.create()
        val engine = Engine()
        try {
            engine.start(window, device)
            engine.resizeFrameBuffer(WIDTH, HEIGHT)
            return views.associate { it.name to engine.frame(device, it) }
        } finally {
            runCatching { engine.destroy() }
            runCatching { device.close() }
            glfwDestroyWindow(window)
        }
    }

    private fun Engine.frame(device: RhiDevice, view: View): ByteArray {
        renderer.renderGraph.getAllPasses().forEach { it.isEnabled = view.passes(it.name) }
        view.setup(this)
        repeat(3) { update(0f) }
        val pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4)
        val target = renderer.frameBuffer.target
        device.readPixels(target, 0, IntRect(0, 0, WIDTH, HEIGHT), PixelFormat.RGBA8, pixels)
        return ByteArray(pixels.capacity()).also { pixels.get(it) }
    }

    private fun Engine.scene(): Scene = checkNotNull(sceneManager.currentScene)

    private fun Engine.stage(eye: Vector3f, target: Vector3f) {
        val scene = Scene("Marks")
        scene.addComponent(EnvironmentComponent(renderFog = false))
        scene.addChild(SceneSun.create())
        val camera = Transform().apply { translation.set(eye) }
        scene.addChild(GameObject("camera").addComponent(camera).addComponent(CameraComponent(isDefault = true)))
        sceneManager.openScene(scene, forceSingle = true)
        camera.lookAt(target)
    }

    private fun Engine.box(at: Vector3f, size: Vector3f, color: Vector4f = GREY, tiltDegrees: Float = 0f) {
        val transform = Transform().apply {
            translation.set(at)
            scale.set(size).div(CUBE_SIZE)
            rotation.x = tiltDegrees
        }
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        val material = Material(baseColor = color, roughnessFactor = 0.9f)
        scene().addChild(GameObject("box").addComponent(transform).also {
            it.attachComponent(RenderComponent(cube, material))
        })
    }

    private fun Engine.line(from: Vector3f, to: Vector3f, normal: Vector3f = UP, width: Float = 0.6f) {
        val strip = scene().surfaceMarks.strip(width)
        val steps = (from.distance(to) / 0.3f).toInt()
        for (i in 0..steps) strip.add(from.lerp(to, i / steps.toFloat(), Vector3f()), normal, DARKNESS)
    }

    private fun Engine.point(name: String, world: Vector3f) {
        update(0f)
        val camera = cameraManager.camera
        val ndc = Matrix4f(camera.projection).mul(camera.view).transformProject(Vector3f(world))
        points[name] = ((ndc.x + 1f) / 2f * WIDTH).toInt() to ((ndc.y + 1f) / 2f * HEIGHT).toInt()
    }

    private fun Engine.meshes(marked: Boolean) {
        stage(Vector3f(0f, 5f, 8f), Vector3f(0f, 0f, 0f))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(40f, 1f, 40f))
        val tilt = Math.toRadians(RAMP_DEGREES.toDouble()).toFloat()
        val normal = Vector3f(UP).rotateX(tilt)
        val along = Vector3f(0f, 0f, 1f).rotateX(tilt)
        val rampTop = Vector3f(4f, 1.2f, 0f)
        box(Vector3f(rampTop).fma(-0.1f, normal), Vector3f(2.5f, 0.2f, 6f), tiltDegrees = RAMP_DEGREES)
        box(Vector3f(-4f, 0.5f, 1f), Vector3f(1.6f, 1f, 1.6f))
        if (marked) {
            line(Vector3f(0f, 0f, 4f), Vector3f(0f, 0f, -4f))
            line(Vector3f(rampTop).fma(2.5f, along), Vector3f(rampTop).fma(-2.5f, along), normal)
            line(Vector3f(-4f, 0f, 4f), Vector3f(-4f, 0f, -4f))
        }
        point(FLOOR, Vector3f(0f, 0f, 0f))
        point(RAMP_LOW, Vector3f(rampTop).fma(1.7f, along))
        point(RAMP_HIGH, Vector3f(rampTop).fma(-2.2f, along))
        point(BESIDE, Vector3f(1f, 0f, 0f))
        point(BEHIND, Vector3f(-4f, 1f, 1f))
    }

    private fun Engine.fog(marked: Boolean) {
        stage(Vector3f(0f, 2f, 20f), Vector3f(0f, 0f, 0f))
        scene().getComponent<EnvironmentComponent>()?.apply {
            renderFog = true
            fogMode = FogMode.LINEAR
            fogStart = 0f
            fogEnd = 40f
            fogColor.set(FOG_GREEN / 255f)
        }
        box(Vector3f(0f, -0.5f, 0f), Vector3f(200f, 1f, 200f))
        if (marked) line(Vector3f(0f, 0f, 10f), Vector3f(0f, 0f, -80f), width = 4f)
        point(FOG_HALF, Vector3f(0f, 0f, 0f))
        point(FOG_FULL, Vector3f(0f, 0f, -40f))
    }

    private fun Engine.far(marked: Boolean, drop: String) {
        stage(Vector3f(0.13f, 3f, 0f), Vector3f(0f, 1f, -40f))
        val top = if (drop == OVER) -0.05f else 0f
        box(Vector3f(0f, top - 0.5f, -150f), Vector3f(61.7f, 1f, 353.3f))
        if (marked) for (x in listOf(-0.8f, 0.8f)) line(Vector3f(x, 0f, -5f), Vector3f(x, 0f, -200f), width = 0.25f)
    }

    private fun Engine.cost() {
        stage(Vector3f(0f, 12f, 14f), Vector3f(0f, 0f, 0f))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(60f, 1f, 60f))
        for (i in 0 until 50) {
            val x = -10f + 0.4f * i
            line(Vector3f(x, 0f, 11f), Vector3f(x, 0f, -13f), width = 0.25f)
        }
        val pass = renderer.renderGraph.getAllPasses().filterIsInstance<SurfaceMarksPass>().single()
        repeat(60) { update(0f) }
        val samples = List(120) { update(0f); pass.executionTimeNs to pass.gpuTimeNs }
        val segments = scene().surfaceMarks.segmentCount(MarkKind.SKID)
        assertEquals(MarkKind.SKID.budget, segments)
        gpuMs = samples.map { it.second }.sorted()[60] / 1e6
        val cpuMs = samples.map { it.first }.sorted()[60] / 1e6
        println("Surface marks, $segments segments: CPU %.3f ms, GPU %.3f ms".format(cpuMs, gpuMs))
    }

    private fun Engine.shown() {
        stage(Vector3f(0f, 3f, 9f), Vector3f(0f, 0f, -4f))
        box(Vector3f(0f, -0.5f, -30f), Vector3f(60f, 1f, 90f), Vector4f(0.35f, 0.35f, 0.38f, 1f))
        for (i in 0 until 6) box(Vector3f(0f, 0.005f, 3f - 6f * i), Vector3f(0.2f, 0.02f, 2f), Vector4f(1f))
        for (radius in listOf(11f, 12.6f)) {
            val strip = scene().surfaceMarks.strip(0.24f)
            for (i in 0..70) {
                val angle = 0.022f * i
                strip.add(Vector3f(-10f + radius * cos(angle), 0f, 4f - radius * sin(angle)), UP, 0.75f)
            }
            strip.end()
        }
    }

    private fun check(backend: String, frames: Map<String, ByteArray>) {
        frames.forEach { (name, rgba) -> png("$backend-$name", rgba) }

        fun ratio(view: String, point: String): Float {
            val (x, y) = points.getValue(point)
            val bare = frames.getValue(view + BARE).green(x, y)
            assertTrue(bare > 20, "$backend: $point is too dark to measure, $bare")
            return frames.getValue(view + MARKED).green(x, y) / bare.toFloat()
        }
        for (under in listOf(FLOOR, RAMP_LOW, RAMP_HIGH)) {
            assertEquals(1f - DARKNESS, ratio(MESHES, under), 0.05f, "$backend: $under")
        }
        for (off in listOf(BESIDE, BEHIND)) assertEquals(1f, ratio(MESHES, off), "$backend: $off")
        val (x, y) = points.getValue(FOG_HALF)
        val fogged = frames.getValue(FOG + BARE).green(x, y)
        val surface = fogged - FOG_GREEN / 2f
        val seen = frames.getValue(FOG + MARKED).green(x, y).toFloat()
        assertEquals(fogged - DARKNESS * surface, seen, 6f, "$backend: only the surface's half of $fogged darkens")
        assertEquals(1f, ratio(FOG, FOG_FULL), 0.02f, "$backend: beyond the fog")

        val on = darkened(frames, FAR + ON)
        val over = darkened(frames, FAR + OVER)
        println("Surface marks $backend, far road: $on pixels on the road, $over over it")
        assertTrue(over > 5000 && abs(on - over) <= over / 50, "$backend: $on pixels of $over on the road")
    }

    private fun darkened(frames: Map<String, ByteArray>, view: String): Int {
        val bare = frames.getValue(view + BARE)
        val marked = frames.getValue(view + MARKED)
        return (0 until HEIGHT).sumOf { y -> (0 until WIDTH).count { x -> bare.green(x, y) - marked.green(x, y) > 5 } }
    }

    private fun png(name: String, rgba: ByteArray) {
        val image = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            val at = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            val (r, g, b) = List(3) { rgba[at + it].toInt() and 255 }
            image.setRGB(x, y, (r shl 16) or (g shl 8) or b)
        }
        OUT.mkdirs()
        ImageIO.write(image, "png", File(OUT, "$name.png"))
    }

    private fun ByteArray.green(x: Int, y: Int): Int = this[(y * WIDTH + x) * 4 + 1].toInt() and 255
}

private val OUT = File("build/ren146")
private val SCENE_PASSES = setOf("GeometryPass", "TransparentPass", "SurfaceMarksPass")
private val OVERLAYS = setOf("DebugPass", "SelectionOutlinePass", "UiPass")
private const val BARE = "-bare"
private const val MARKED = "-marked"
private const val MESHES = "meshes"
private const val FOG = "fog"
private const val FAR = "far"
private const val ON = "-on"
private const val OVER = "-over"
private const val COST = "cost"
private const val SHOWN = "shown"
private const val FLOOR = "floor"
private const val RAMP_LOW = "low on the ramp"
private const val RAMP_HIGH = "high on the ramp"
private const val RAMP_DEGREES = 20f
private const val BESIDE = "beside a mark"
private const val BEHIND = "box over a mark"
private const val FOG_HALF = "half fog"
private const val FOG_FULL = "full fog"
private val UP = Vector3f(0f, 1f, 0f)
private val GREY = Vector4f(0.6f, 0.6f, 0.6f, 1f)
private const val FOG_GREEN = 190f
private const val DARKNESS = 0.6f
private const val CUBE_SIZE = 2f
private const val MAX_GPU_MS = 0.5
private const val WIDTH = 1280
private const val HEIGHT = 720
