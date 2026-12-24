package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@GpuTest
class SurfaceHolesGpuTest {
    private val gpu = MarksGpuStage(File("build/ren147"))
    private var gpuMs = -1.0

    @Test
    fun Holes_OpenGl_AreLitTexturedAndTinted() {
        assumeTrue(glfwInit(), "no GLFW")
        check("gl", gpu.render(views, vulkan = false))
        assertTrue(gpuMs in 0.0..MAX_GPU_MS, "$gpuMs ms for ${MarkKind.HOLE.budget} holes")
    }

    @Test
    fun Holes_Vulkan_LookAsOnOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        val gl = gpu.render(views, vulkan = false)
        val errors = VulkanDevice.validationErrors
        val vulkan = gpu.render(views, vulkan = true)
        check("vulkan", vulkan)
        for (name in listOf(WALL, SHADOW, LAMP, FOG, FAR + ON)) {
            val diff = FrameDiff(gl.getValue(name), vulkan.getValue(name))
            println("Surface holes, Vulkan vs OpenGL, $name: ${diff.summary()}")
            assertTrue(diff.meets(FrameDiff.Tolerance(0.5, 4, 0.99)), "$name: ${diff.summary()}")
        }
        assertEquals(errors, VulkanDevice.validationErrors, "Vulkan validation errors")
    }

    private val views = listOf(
        sceneView(WALL) { wall() },
        sceneView(SHADOW) { shadow() },
        sceneView(LAMP) { lamp() },
        sceneView(FOG) { fog() },
        sceneView(FAR + ON + BARE) { far(0f, holes = false) },
        sceneView(FAR + OVER + BARE) { far(0.05f, holes = false) },
        sceneView(FAR + ON) { far(0f) },
        sceneView(FAR + OVER) { far(0.05f) },
        MarksGpuStage.View(COST, { it !in OVERLAYS }) { cost() },
        MarksGpuStage.View(SHOWN, { it !in OVERLAYS }) { shown() },
    )

    private fun sceneView(name: String, setup: Engine.() -> Unit) =
        MarksGpuStage.View(name, { it in SCENE_PASSES }, setup)

    @Suppress("LongParameterList")
    private fun Engine.hole(
        name: String, point: Vector3f, normal: Vector3f, size: Float, texture: HoleTexture = HoleTexture.CONCRETE,
        tint: Vector4f = Vector4f(1f),
    ) {
        assertTrue(scene().surfaceMarks.hole(point, normal, size, texture, tint))
        gpu.point(this, name, point)
        val side = if (abs(normal.y) > 0.5f) Vector3f(0f, 0f, 1f) else Vector3f(0f, 1f, 0f)
        gpu.point(this, name + RIGHT, Vector3f(point).add(size / 2f, 0f, 0f))
        gpu.point(this, name + UP_SIDE, Vector3f(point).fma(size / 2f, side))
    }

    private fun Engine.wall() {
        stage(Vector3f(0f, 0f, 7f), Vector3f(0f, 0f, 0f))
        box(Vector3f(0f, 0f, -0.5f), Vector3f(20f, 12f, 1f))
        HoleTexture.entries.forEachIndexed { i, texture ->
            hole(texture.name, Vector3f(-3f + 2f * i, 1f, 0f), TOWARD_CAMERA, 1.8f, texture)
        }
        hole(TINTED, Vector3f(-1f, -1.2f, 0f), TOWARD_CAMERA, 1.8f, tint = Vector4f(1f, 0.3f, 0.3f, 1f))
        hole(FAINT, Vector3f(1f, -1.2f, 0f), TOWARD_CAMERA, 1.8f, tint = Vector4f(1f, 1f, 1f, 0.5f))
        gpu.point(this, SURFACE, Vector3f(0f, 0f, 0f))
    }

    private fun Engine.shadow() {
        val sun = DirectionalLightComponent(direction = Vector3f(-0.2f, -1f, 0f))
        stage(Vector3f(0f, 2.5f, 7f), Vector3f(0f, 0f, 0f), sun)
        box(Vector3f(0f, -0.5f, 0f), Vector3f(40f, 1f, 40f))
        box(Vector3f(0f, 3f, 0f), Vector3f(3f, 0.2f, 3f))
        hole(IN_SHADOW, Vector3f(-0.6f, 0f, 0f), UP, 1.2f)
        hole(IN_SUN, Vector3f(3f, 0f, 0f), UP, 1.2f)
        gpu.point(this, FLOOR_SHADOW, Vector3f(-1.4f, 0f, 0f))
        gpu.point(this, FLOOR_SUN, Vector3f(2.2f, 0f, 0f))
    }

    private fun Engine.lamp() {
        stage(Vector3f(0f, 5f, 5f), Vector3f(0f, 0f, 0f), DirectionalLightComponent(intensity = 0f))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(40f, 1f, 40f))
        val light = PointLightComponent(color = Vector3f(0f, 0f, 1f), intensity = 12f)
        val at = Transform().apply { translation.set(0f, 2f, 0f) }
        scene().addChild(GameObject("lamp").addComponent(at).addComponent(light))
        hole(LAMP, Vector3f(0f, 0f, 0f), UP, 1.5f)
    }

    private fun Engine.fog() {
        stage(Vector3f(0f, 12f, 16f), Vector3f(0f, 0f, 0f))
        scene().getComponent<EnvironmentComponent>()?.apply {
            renderFog = true
            fogMode = FogMode.LINEAR
            fogStart = 0f
            fogEnd = 40f
            fogColor.set(FOG_GREEN / 255f)
        }
        box(Vector3f(0f, -0.5f, 0f), Vector3f(200f, 1f, 200f))
        hole(FOG_HALF, Vector3f(0f, 0f, 0f), UP, 4f)
        hole(FOG_FULL, Vector3f(0f, 0f, -30f), UP, 8f)
    }

    private fun Engine.far(behind: Float, holes: Boolean = true) {
        stage(Vector3f(0f, 3f, 60f), Vector3f(10f, 3f, 0f))
        box(Vector3f(0f, 0f, -0.5f - behind), Vector3f(120f, 40f, 1f))
        if (!holes) return
        for (i in 0 until 60) {
            val point = Vector3f(-9f + 2f * (i % 20), 1f + 2f * (i / 20), 0f)
            scene().surfaceMarks.hole(point, TOWARD_CAMERA, 1f, HoleTexture.DEFAULT)
        }
    }

    private fun Engine.cost() {
        stage(Vector3f(0f, 0f, 4f), Vector3f(0f, 0f, 0f))
        box(Vector3f(0f, 0f, -0.5f), Vector3f(20f, 12f, 1f))
        val pass = renderer.renderGraph.getAllPasses().filterIsInstance<SurfaceMarksPass>().single()
        repeat(60) { update(0f) }
        val random = Random(1)
        repeat(300) {
            val point = Vector3f(random.nextFloat() * 6f - 3f, random.nextFloat() * 3f - 1.5f, 0f)
            scene().surfaceMarks.hole(point, TOWARD_CAMERA, 0.25f, HoleTexture.entries[it % HoleTexture.entries.size])
        }
        repeat(60) { update(0f) }
        val samples = List(120) { update(0f); pass.executionTimeNs to pass.gpuTimeNs }
        val holes = scene().surfaceMarks.segmentCount(MarkKind.HOLE)
        assertEquals(MarkKind.HOLE.budget, holes)
        gpuMs = samples.map { it.second }.sorted()[60] / 1e6
        val cpuMs = samples.map { it.first }.sorted()[60] / 1e6
        println("Surface marks, $holes holes: CPU %.3f ms, GPU %.3f ms".format(cpuMs, gpuMs))
    }

    private fun Engine.shown() {
        stage(Vector3f(0f, 1.6f, 2.6f), Vector3f(0f, 1.2f, 0f))
        val textures = listOf(
            EngineDefaults.Textures.ASPHALT, EngineDefaults.Textures.WOOD_BROWN, EngineDefaults.Textures.METAL,
            EngineDefaults.Textures.CONCRETE_SIMPLE,
        )
        val random = Random(3)
        box(Vector3f(0f, -0.5f, 0f), Vector3f(20f, 1f, 20f))
        for ((i, path) in textures.withIndex()) {
            val x = -1.8f + 1.2f * i
            val material = Material(baseColorTexture = assetsManager.getTexture(path), roughnessFactor = 0.9f)
            box(Vector3f(x, 1.2f, -0.5f), Vector3f(1.15f, 2.4f, 1f), material)
            repeat(9) {
                val point = Vector3f(x + random.nextFloat() * 0.9f - 0.45f, 0.6f + random.nextFloat() * 1.3f, 0f)
                scene().surfaceMarks.hole(point, TOWARD_CAMERA, 0.14f, HoleTexture.entries[i])
            }
        }
    }

    private fun check(backend: String, frames: Map<String, ByteArray>) {
        gpu.save(backend, frames)
        checkWall(backend, frames.getValue(WALL))
        checkLight(backend, frames)

        val fog = frames.getValue(FOG)
        assertEquals(FOG_GREEN / 2f, center(fog, FOG_HALF)[1], 16f, "$backend: a black hole half in the fog")
        assertEquals(FOG_GREEN, center(fog, FOG_FULL)[1], 2f, "$backend: a hole beyond the fog")

        val on = changed(frames, ON)
        val over = changed(frames, OVER)
        println("Surface holes $backend, far wall: $on pixels on the wall, $over in front of it")
        assertTrue(over > 1000 && abs(on - over) <= over / 50, "$backend: $on pixels of $over on the wall")
    }

    private fun checkWall(backend: String, frame: ByteArray) {
        val surface = center(frame, SURFACE)[1]
        for (texture in HoleTexture.entries) {
            val middle = center(frame, texture.name)[1]
            assertTrue(middle < 0.35f * surface, "$backend: the middle of $texture is $middle on $surface")
        }
        fun warmth(hole: String) = ring(frame, hole, 0.38f).let { it[0] / it[2] }
        val wood = warmth(HoleTexture.WOOD.name)
        val stone = warmth(HoleTexture.CONCRETE.name)
        assertTrue(wood > 1.2f * stone, "$backend: wood $wood, concrete $stone")
        val lip = ring(frame, HoleTexture.METAL.name, 0.3f)[1]
        val dent = ring(frame, HoleTexture.METAL.name, 0.45f)[1]
        assertTrue(lip > 1.2f * dent, "$backend: the metal's lip $lip, around it $dent")
        val crater = ring(frame, HoleTexture.CONCRETE.name, 0.4f)[1]
        val dust = ring(frame, HoleTexture.DEFAULT.name, 0.4f)[1]
        assertTrue(crater > 1.15f * dust, "$backend: concrete $crater, default $dust")

        val tinted = ring(frame, TINTED, 0.4f)
        assertTrue(tinted[1] < 0.6f * crater && tinted[0] > 1.5f * tinted[1], "$backend: tinted ${tinted.toList()}")
        val black = center(frame, HoleTexture.CONCRETE.name)[1]
        assertEquals((surface + black) / 2f, center(frame, FAINT)[1], 8f, "$backend: half opaque")
    }

    private fun checkLight(backend: String, frames: Map<String, ByteArray>) {
        val frame = frames.getValue(SHADOW)
        val hole = ring(frame, IN_SHADOW, 0.4f)[1] / ring(frame, IN_SUN, 0.4f)[1]
        val floor = center(frame, FLOOR_SHADOW)[1] / center(frame, FLOOR_SUN)[1]
        println("Surface holes $backend, shadow over sun: hole $hole, floor $floor")
        assertTrue(floor < 0.85f, "$backend: the floor has no shadow, $floor")
        assertEquals(floor, hole, 0.08f, "$backend: a hole in the shadow darkens like its floor")
        val lit = ring(frames.getValue(LAMP), LAMP, 0.4f)
        assertTrue(lit[2] > 60f && lit[2] > 1.5f * lit[0], "$backend: a hole under a blue lamp is ${lit.toList()}")
    }

    private fun center(frame: ByteArray, point: String): FloatArray {
        val (x, y) = gpu.points.getValue(point)
        return FloatArray(3) { frame.channel(x, y, it).toFloat() }
    }

    /** The mean colour on a circle around the hole, [radius] of the way to the edge of its picture. */
    private fun ring(frame: ByteArray, hole: String, radius: Float): FloatArray {
        val (cx, cy) = gpu.points.getValue(hole)
        val (rx, ry) = gpu.points.getValue(hole + RIGHT)
        val (ux, uy) = gpu.points.getValue(hole + UP_SIDE)
        val sum = FloatArray(3)
        for (i in 0 until RING_SAMPLES) {
            val angle = 2.0 * PI * i / RING_SAMPLES
            val across = radius * cos(angle)
            val along = radius * sin(angle)
            val x = (cx + across * (rx - cx) + along * (ux - cx)).roundToInt()
            val y = (cy + across * (ry - cy) + along * (uy - cy)).roundToInt()
            for (c in 0..2) sum[c] += frame.channel(x, y, c) / RING_SAMPLES.toFloat()
        }
        return sum
    }

    private fun changed(frames: Map<String, ByteArray>, view: String): Int {
        val bare = frames.getValue(FAR + view + BARE)
        val laid = frames.getValue(FAR + view)
        return (0 until HEIGHT).sumOf { y ->
            (0 until WIDTH).count { x -> abs(bare.green(x, y) - laid.green(x, y)) > 10 }
        }
    }
}

private val SCENE_PASSES = setOf("ShadowPass", "GeometryPass", "TransparentPass", "SurfaceMarksPass")
private val TOWARD_CAMERA = Vector3f(0f, 0f, 1f)
private const val WALL = "wall"
private const val SHADOW = "shadow"
private const val LAMP = "lamp"
private const val FOG = "fog"
private const val FAR = "far"
private const val BARE = "-bare"
private const val ON = "-on"
private const val OVER = "-over"
private const val COST = "cost"
private const val SHOWN = "shown"
private const val RIGHT = " right"
private const val UP_SIDE = " up"
private const val SURFACE = "surface"
private const val TINTED = "tinted"
private const val FAINT = "faint"
private const val IN_SHADOW = "in shadow"
private const val IN_SUN = "in sun"
private const val FLOOR_SHADOW = "floor in shadow"
private const val FLOOR_SUN = "floor in sun"
private const val FOG_HALF = "half fog"
private const val FOG_FULL = "full fog"
private const val FOG_GREEN = 190f
private const val RING_SAMPLES = 64
private const val MAX_GPU_MS = 0.2
