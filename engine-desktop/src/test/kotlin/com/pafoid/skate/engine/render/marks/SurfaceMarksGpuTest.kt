package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.passes.SurfaceMarksPass
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@GpuTest
class SurfaceMarksGpuTest {
    private val gpu = MarksGpuStage(File("build/ren146"))
    private var gpuMs = -1.0

    @Test
    fun Marks_OpenGl_DarkenOnlyTheSurfaceTheyLieOn() {
        assumeTrue(glfwInit(), "no GLFW")
        check("gl", gpu.render(views, vulkan = false))
        assertTrue(gpuMs in 0.0..MAX_GPU_MS, "$gpuMs ms for ${MarkKind.SKID.budget} segments")
    }

    @Test
    fun Marks_Vulkan_LookAsOnOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        val gl = gpu.render(views, vulkan = false)
        val errors = VulkanDevice.validationErrors
        val vulkan = gpu.render(views, vulkan = true)
        check("vulkan", vulkan)
        for (view in views.filter { it.name.endsWith(MARKED) }) {
            val diff = FrameDiff(gl.getValue(view.name), vulkan.getValue(view.name))
            println("Surface marks, Vulkan vs OpenGL, ${view.name}: ${diff.summary()}")
            assertTrue(diff.meets(FrameDiff.Tolerance(0.5, 4, 0.99)), "${view.name}: ${diff.summary()}")
        }
        assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    private val views: List<MarksGpuStage.View> = buildList {
        for (suffix in listOf(BARE, MARKED)) {
            val marked = suffix == MARKED
            add(sceneView(MESHES + suffix) { meshes(marked) })
            add(sceneView(FOG + suffix) { fog(marked) })
            for (drop in listOf(ON, OVER)) add(sceneView(FAR + drop + suffix) { far(marked, drop) })
        }
        add(MarksGpuStage.View(COST, { it !in OVERLAYS }) { cost() })
        add(MarksGpuStage.View(SHOWN, { it !in OVERLAYS }) { shown() })
    }

    private fun sceneView(name: String, setup: Engine.() -> Unit) =
        MarksGpuStage.View(name, { it in SCENE_PASSES }, setup)

    private fun Engine.line(from: Vector3f, to: Vector3f, normal: Vector3f = UP, width: Float = 0.6f) {
        val strip = scene().surfaceMarks.strip(width)
        val steps = (from.distance(to) / 0.3f).toInt()
        for (i in 0..steps) strip.add(from.lerp(to, i / steps.toFloat(), Vector3f()), normal, DARKNESS)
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
        gpu.point(this, FLOOR, Vector3f(0f, 0f, 0f))
        gpu.point(this, RAMP_LOW, Vector3f(rampTop).fma(1.7f, along))
        gpu.point(this, RAMP_HIGH, Vector3f(rampTop).fma(-2.2f, along))
        gpu.point(this, BESIDE, Vector3f(1f, 0f, 0f))
        gpu.point(this, BEHIND, Vector3f(-4f, 1f, 1f))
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
        gpu.point(this, FOG_HALF, Vector3f(0f, 0f, 0f))
        gpu.point(this, FOG_FULL, Vector3f(0f, 0f, -40f))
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
        gpu.save(backend, frames)

        fun ratio(view: String, point: String): Float {
            val (x, y) = gpu.points.getValue(point)
            val bare = frames.getValue(view + BARE).green(x, y)
            assertTrue(bare > 20, "$backend: $point is too dark to measure, $bare")
            return frames.getValue(view + MARKED).green(x, y) / bare.toFloat()
        }
        for (under in listOf(FLOOR, RAMP_LOW, RAMP_HIGH)) {
            assertEquals(1f - DARKNESS, ratio(MESHES, under), 0.05f, "$backend: $under")
        }
        for (off in listOf(BESIDE, BEHIND)) assertEquals(1f, ratio(MESHES, off), "$backend: $off")
        val (x, y) = gpu.points.getValue(FOG_HALF)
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
}

private val SCENE_PASSES = setOf("GeometryPass", "TransparentPass", "SurfaceMarksPass")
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
private const val FOG_GREEN = 190f
private const val DARKNESS = 0.6f
private const val MAX_GPU_MS = 0.5
