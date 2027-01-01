package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.CloudCompositePass
import com.pafoid.skate.engine.render.renderer.passes.CloudMarchPass
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Quaternionf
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
class SceneDepthMsaaGpuTest {
    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
        PostProcessConfig.shared.quality = PostProcessQuality.DEFAULT
    }

    private fun Engine.stage(build: Scene.() -> Unit) {
        val scene = Scene("Edges")
        scene.addComponent(EnvironmentComponent(skyColor = Vector3f(), renderFog = false, windSpeed = 0f))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        scene.build()
        sceneManager.openScene(scene)
        if (sceneManager.currentScene !== scene) sceneManager.switchScene(scene)
    }

    private fun Engine.box(
        scene: Scene, at: Vector3f, halfSize: Vector3f, grey: Float, turn: Quaternionf = Quaternionf(),
    ) {
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        val material = Material(baseColor = Vector4f(grey, grey, grey, 1f), roughnessFactor = 1f)
        val transform = Transform(at).apply {
            scale.set(halfSize)
            setOrientation(turn)
        }
        scene.addChild(GameObject("Box").addComponent(transform).addComponent(RenderComponent(cube, material)))
    }

    private fun turn(yaw: Float = 0f, pitch: Float = 0f, roll: Float = 0f): Quaternionf =
        Quaternionf().rotationYXZ(yaw, pitch, roll)

    private fun Engine.water() {
        stage {
            box(this, Vector3f(0f, -9f, 0f), Vector3f(60f, 1f, 60f), 0.3f)
            box(this, Vector3f(-7f, 1f, 0f), Vector3f(4f, 0.2f, 4f), 0.25f, turn(yaw = 0.2f))
            box(this, Vector3f(2f, 0f, -1f), Vector3f(3f, 0.5f, 6f), 0.4f, turn(-0.05f, pitch = 0.25f))
            addChild(GameObject("Ocean").addComponent(OceanComponent(waves = mutableListOf(), windDrivenWaves = false)))
        }
        look(Vector3f(0f, 9f, 14f), Vector3f(0f, 0f, 0f))
    }

    private fun Engine.farWater() {
        stage {
            for ((i, z) in listOf(0f, -60f, -140f).withIndex()) {
                box(this, Vector3f(i * 30f - 30f, 2f, z), Vector3f(14f, 1.2f, 20f), 0.25f, turn(0.1f * i - 0.1f))
            }
            addChild(GameObject("Ocean").addComponent(OceanComponent(waves = mutableListOf(), windDrivenWaves = false)))
        }
        look(Vector3f(0f, 30f, 110f), Vector3f(0f, 0f, -20f))
    }

    private fun Engine.smoke() {
        val puff = ParticleEmitter(
            shape = EmissionShape.POINT, emissionRate = 0f, burstCount = 1, looping = false, seed = 1, softness = 0.5f,
            lifetimeMin = 100f, lifetimeMax = 100f, speedMin = 0f, speedMax = 0f, startSize = 9f, endSize = 9f,
            startColor = Vector4f(0f, 0f, 0f, 1f), endColor = Vector4f(0f, 0f, 0f, 1f),
        )
        stage {
            box(this, Vector3f(0f, 0f, -10f), Vector3f(30f, 30f, 0.5f), 0.9f)
            box(this, Vector3f(0f, 0f, 0f), Vector3f(0.5f, 1.2f, 0.5f), 0.3f, turn(roll = 0.2f))
            addChild(GameObject("Smoke").addComponent(Transform(Vector3f(0f, 0f, -4f))).addComponent(puff))
        }
        look(Vector3f(0f, 0f, 5f), Vector3f(0f, 0f, 0f))
        val particles = checkNotNull(systemManager.getSystem<ParticleSystem>()) { "no particle system" }
        particles.enabled = true
        update(0f)
        val scene = checkNotNull(sceneManager.currentScene)
        scene.isRunning = true
        repeat(10) { particles.update(1f / 60f) }
        scene.isRunning = false
        particles.enabled = false
        check(puff.runtime.pool.count > 0) { "no live particle" }
    }

    private fun Engine.clouds() {
        stage {
            box(this, Vector3f(0f, 2f, 0f), Vector3f(1f, 1.2f, 0.5f), 0.9f, turn(roll = 0.2f))
            addComponent(
                CloudLayerComponent(
                    quality = CloudQuality.VOLUMETRIC, coverage = 1f, density = 2f, altitude = 3f, thickness = 60f,
                ),
            )
        }
        look(Vector3f(0f, 1f, 5f), Vector3f(0f, 2.2f, 0f))
        val passes = renderer.renderGraph.getAllPasses()
        passes.filterIsInstance<CloudMarchPass>().single().settled = true
        update(0f)
        val composite = passes.filterIsInstance<CloudCompositePass>().single()
        check(composite.drew && composite.tier == CloudTier.VOLUMETRIC) { "clouds: ${composite.tier}" }
    }

    private fun views(vararg scenes: Pair<String, Engine.() -> Unit>) = scenes.flatMap { (name, setup) ->
        SAMPLES.map { samples ->
            ParityView("$name-$samples", BackendParityHarness.MAIN, { it in PASSES }) { engine ->
                MsaaSettings.samples = samples
                PostProcessConfig.shared.quality = PostProcessQuality.LOW
                engine.setup()
            }
        }
    }

    @Test
    fun Edges_AreNoBrighterAndNoDarkerThanBothSides_OnOpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        assertClean("gl", gl = true, { OpenGlDevice.create() })
    }

    @Test
    fun Edges_AreNoBrighterAndNoDarkerThanBothSides_OnVulkan() {
        val errors = BackendParityHarness.assumeVulkan()
        assertClean("vulkan", gl = false, { VulkanDevice.create() })
        BackendParityHarness.assertNoValidationErrorsSince(errors)
    }

    @Test
    fun Edges_AreNoBrighterAndNoDarkerThanBothSides_OnGles() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        assertClean("gles", gl = false, {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi)
        }, GlesTestContext::hints, cloudsInScene = false)
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
    }

    private fun assertClean(
        tag: String, gl: Boolean, device: () -> RhiDevice, hints: (() -> Unit)? = null, cloudsInScene: Boolean = true,
    ) {
        val scenes = listOfNotNull<Pair<String, Engine.() -> Unit>>(
            "water" to { water() }, "far-water" to { farWater() }, "smoke" to { smoke() },
            ("clouds" to fun Engine.() { clouds() }).takeIf { cloudsInScene },
        )
        val harness = BackendParityHarness(File("build/ren164"), WIDTH, HEIGHT)
        val frames = harness.renderAll(device, gl, views(*scenes.toTypedArray()), hints)
        frames.forEach { (name, frame) -> harness.png("$name-$tag", frame) }
        val failures = ArrayList<String>()
        for ((scene, _) in scenes) for (samples in SAMPLES.drop(1)) {
            val one = frames.getValue("$scene-0")
            val several = frames.getValue("$scene-$samples")
            val smoothed = (0 until WIDTH * HEIGHT).count { abs(luma(one, it) - luma(several, it)) > TOLERANCE }
            val (darker, brighter) = outOfRange(one, several)
            println("ren164 $tag $scene at $samples: $smoothed smoothed, $darker too dark, $brighter too bright")
            if (smoothed < MIN_SMOOTHED) failures += "$scene at $samples: only $smoothed pixels smoothed"
            if (darker + brighter > 0) failures += "$scene at $samples: $darker pixels too dark, $brighter too bright"
        }
        assertTrue(failures.isEmpty(), "$tag: $failures")
    }

    private fun outOfRange(one: ByteArray, several: ByteArray): Pair<Int, Int> {
        var darker = 0
        var brighter = 0
        for (y in REACH until HEIGHT - REACH) for (x in REACH until WIDTH - REACH) {
            val around = (-REACH..REACH).flatMap { dy ->
                (-REACH..REACH).map { dx -> luma(one, (y + dy) * WIDTH + x + dx) }
            }
            val at = luma(several, y * WIDTH + x)
            if (at < around.min() - TOLERANCE) darker++
            if (at > around.max() + TOLERANCE) brighter++
        }
        return darker to brighter
    }

    private fun luma(rgba: ByteArray, p: Int): Int =
        (channel(rgba, p, 0) * 3 + channel(rgba, p, 1) * 6 + channel(rgba, p, 2)) / 10

    private fun channel(rgba: ByteArray, p: Int, c: Int): Int = rgba[p * 4 + c].toInt() and 255

    private companion object {
        const val WIDTH = 640
        const val HEIGHT = 360
        const val REACH = 2
        const val TOLERANCE = 16
        const val MIN_SMOOTHED = 100
        val SAMPLES = listOf(0, 2, 4)
        val PASSES = setOf(
            "ShadowPass", "GeometryPass", "WaterPass", "ParticlePass", "CloudMarchPass", "CloudCompositePass",
        )
    }
}
