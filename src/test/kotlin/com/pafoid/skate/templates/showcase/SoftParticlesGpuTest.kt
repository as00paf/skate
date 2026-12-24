package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DEFAULT_SOFTNESS
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.render.renderer.passes.ParticlePass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class SoftParticlesGpuTest {
    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private fun puff(softness: Float) = ParticleEmitter(
        shape = EmissionShape.POINT, emissionRate = 0f, burstCount = 1, looping = false, seed = 1, softness = softness,
        lifetimeMin = 100f, lifetimeMax = 100f, speedMin = 0f, speedMax = 0f, startSize = PUFF, endSize = PUFF,
        startColor = Vector4f(0f, 0f, 0f, 0.8f), endColor = Vector4f(0f, 0f, 0f, 0.8f),
    )

    private fun smoke(softness: Float) = ParticleEmitter(
        shape = EmissionShape.SPHERE, shapeRadius = 0.6f, emissionRate = 22f, seed = 5, softness = softness,
        lifetimeMin = 1.5f, lifetimeMax = 2.5f, speedMin = 0.1f, speedMax = 0.5f, startSize = 0.9f, endSize = 2.2f,
        startColor = Vector4f(0.12f, 0.11f, 0.1f, 0.6f), endColor = Vector4f(0.35f, 0.34f, 0.33f, 0f),
    ).apply { gravity.set(0f, 0.3f, 0f) }

    private fun fire(softness: Float) = ParticleEmitter(
        shape = EmissionShape.SPHERE, shapeRadius = 0.5f, emissionRate = 40f, seed = 6, softness = softness,
        additive = true,
        lifetimeMin = 0.4f, lifetimeMax = 0.9f, speedMin = 0.2f, speedMax = 0.9f, startSize = 1.1f, endSize = 0.6f,
        startColor = Vector4f(1f, 0.45f, 0.1f, 0.4f), endColor = Vector4f(0.9f, 0.12f, 0.02f, 0f),
    ).apply { gravity.set(0f, 1.5f, 0f) }

    private fun Engine.stage(vararg placed: Pair<Vector3f, ParticleEmitter>): Scene {
        val scene = Scene("Soft particles")
        scene.addComponent(EnvironmentComponent(renderFog = false))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        box(scene, Vector3f(0f, -0.5f, 0f), Vector3f(30f, 0.5f, 30f))
        box(scene, Vector3f(2.6f, 0.7f, -0.2f), Vector3f(0.7f, 0.7f, 0.7f))
        placed.forEachIndexed { i, (at, emitter) ->
            scene.addChild(GameObject("Emitter $i").addComponent(Transform(at)).addComponent(emitter))
        }
        sceneManager.openScene(scene)
        if (sceneManager.currentScene !== scene) sceneManager.switchScene(scene)
        look(Vector3f(0.6f, 1.5f, 6f), Vector3f(0.6f, 0.7f, 0f))
        val particles = checkNotNull(systemManager.getSystem<ParticleSystem>()) { "no particle system" }
        particles.enabled = true
        update(0f)
        scene.isRunning = true
        repeat(120) { particles.update(1f / 60f) }
        scene.isRunning = false
        particles.enabled = false
        placed.forEach { (_, emitter) -> check(emitter.runtime.pool.count > 0) { "no live particles" } }
        return scene
    }

    private fun Engine.box(scene: Scene, at: Vector3f, halfSize: Vector3f) {
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        val material = Material(baseColor = Vector4f(0.75f, 0.72f, 0.66f, 1f), roughnessFactor = 0.95f)
        val transform = Transform(at).apply { scale.set(halfSize) }
        scene.addChild(GameObject("Box").addComponent(transform).addComponent(RenderComponent(cube, material)))
    }

    private fun Engine.effects(softness: Float) = stage(
        Vector3f(-1.4f, 0.3f, 0f) to fire(softness),
        Vector3f(1.7f, 0.4f, 0.3f) to smoke(softness),
    )

    private fun view(name: String, setup: Engine.() -> Unit) =
        ParityView(name, BackendParityHarness.MAIN, { it in PASSES }) { it.setup() }

    private val views = listOf(
        view(BARE) { stage() },
        view(PUFF_HARD) { stage(Vector3f(0f, 0.3f, 0f) to puff(0f)) },
        view(PUFF_SOFT) { stage(Vector3f(0f, 0.3f, 0f) to puff(DEFAULT_SOFTNESS)) },
        view("before") { effects(0f) },
        view("after") { effects(DEFAULT_SOFTNESS) },
    )

    private val cost = view("cost") {
        stage(Vector3f(0.6f, 0.4f, 2f) to smoke(DEFAULT_SOFTNESS))
        look(Vector3f(0.6f, 0.9f, 4.4f), Vector3f(0.6f, 0.6f, 0f))
        resizeFrameBuffer(1920, 1080)
        val emitter = smokeOf(checkNotNull(sceneManager.currentScene))
        val pass = renderer.renderGraph.getAllPasses().filterIsInstance<ParticlePass>().single()
        val samples = mapOf(0f to ArrayList<Long>(), DEFAULT_SOFTNESS to ArrayList())
        repeat(12) { batch ->
            for ((softness, times) in samples) {
                emitter.softness = softness
                repeat(40) {
                    update(0f)
                    if (batch > 1 && it > 9) times += pass.gpuTimeNs
                }
            }
        }
        val (hard, soft) = samples.values.map { it.sorted()[it.size / 2] / 1e6 }
        println(
            "Soft particles at 1920x1080, ${emitter.runtime.pool.count} smoke sprites filling the view: " +
                "GPU %.3f ms hard, %.3f ms soft, +%.3f ms".format(hard, soft, soft - hard),
        )
        costMs = soft - hard
        resizeFrameBuffer(WIDTH, HEIGHT)
    }
    private var costMs = Double.NaN

    private fun smokeOf(scene: Scene): ParticleEmitter =
        scene.children.firstNotNullOf { go -> go.components.firstNotNullOfOrNull { it as? ParticleEmitter } }

    @Test
    fun Puff_CrossingTheFloor_FadesOnVulkanAsOnOpenGl() {
        val before = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/ren151-vulkan"), WIDTH, HEIGHT)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val vulkan = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        val (report, failures) = harness.compare("Soft particles", views - views.first(), gl, vulkan) { TOLERANCE }
        assertNoCut("Vulkan", vulkan)
        assertTrue(failures.isEmpty(), report)
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    @Test
    fun Puff_CrossingTheFloor_FadesOnGlesAsOnOpenGl() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        val harness = BackendParityHarness(File("build/ren151-gles"), WIDTH, HEIGHT, candidate = "OpenGL ES")
        val gl = harness.renderAll({ OpenGlDevice.create(allowBlockCompression = false) }, gl = true, views)
        val create = {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi)
        }
        val gles = harness.renderAll(create, gl = false, views, contextHints = GlesTestContext::hints)
        val (report, failures) = harness.compare("Soft particles", views - views.first(), gl, gles) { TOLERANCE }
        assertNoCut("OpenGL", gl)
        assertNoCut("OpenGL ES", gles)
        assertTrue(failures.isEmpty(), report)
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
    }

    @Test
    fun Fade_At1080p_CostsLittle() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren151-cost"), WIDTH, HEIGHT)
        harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(cost))
        assertTrue(costMs < MAX_COST_MS, "$costMs ms")
    }

    private fun assertNoCut(backend: String, frames: Map<String, ByteArray>) {
        val bare = frames.getValue(BARE)
        val (hard, soft) = listOf(PUFF_HARD, PUFF_SOFT).map { darkening(bare, frames.getValue(it)) }
        val hardStep = largestStep(hard)
        val softStep = largestStep(soft)
        println("Soft particles $backend, largest row step: hard %.1f, soft %.1f".format(hardStep, softStep))
        assertTrue(hardStep > 25 && softStep < 0.2 * hardStep, "$backend: cut $softStep of $hardStep")
        assertTrue(hard.max() - soft.max() < 2, "$backend: far from the floor ${soft.max()} of ${hard.max()}")
    }

    private fun darkening(bare: ByteArray, frame: ByteArray): List<Double> = List(HEIGHT) { y ->
        val columns = COLUMNS
        columns.sumOf { x ->
            val at = (y * WIDTH + x) * 4 + 1
            abs((bare[at].toInt() and 255) - (frame[at].toInt() and 255))
        } / columns.count().toDouble()
    }

    private fun largestStep(rows: List<Double>): Double = rows.zipWithNext { a, b -> abs(a - b) }.max()

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val PUFF = 2f
        const val BARE = "bare"
        const val PUFF_HARD = "puff-before"
        const val PUFF_SOFT = "puff-after"
        const val MAX_COST_MS = 0.5
        val COLUMNS = 540..590
        val PASSES = setOf("ShadowPass", "GeometryPass", "TransparentPass", "ParticlePass")
        val TOLERANCE = FrameDiff.Tolerance(maxMean = 0.25, channel = 2, minShareWithin = 0.999)
    }
}
