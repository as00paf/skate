package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PointLightComponent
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
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.requireComponent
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
import kotlin.math.cos
import kotlin.math.sin

@GpuTest
class LitParticlesGpuTest {
    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private fun puff(lit: Boolean, brightness: Float = 1f) = ParticleEmitter(
        shape = EmissionShape.POINT, emissionRate = 0f, burstCount = 1, looping = false, seed = 1, softness = 0f,
        lit = lit, litBrightness = brightness,
        lifetimeMin = 100f, lifetimeMax = 100f, speedMin = 0f, speedMax = 0f, startSize = 2f, endSize = 2f,
        startColor = Vector4f(1f), endColor = Vector4f(1f),
    )

    private fun powder(lit: Boolean, brightness: Float = 1f) = ParticleEmitter(
        shape = EmissionShape.SPHERE, shapeRadius = 0.7f, emissionRate = 45f, seed = 5, lit = lit,
        lifetimeMin = 1f, lifetimeMax = 2f, speedMin = 0.1f, speedMax = 0.6f, startSize = 0.4f, endSize = 1.5f,
        litBrightness = brightness,
        startColor = Vector4f(1f, 1f, 1f, 0.85f), endColor = Vector4f(1f, 1f, 1f, 0f),
    )

    private fun many() = ParticleEmitter(
        shape = EmissionShape.BOX, emissionRate = 0f, burstCount = MANY, maxParticles = MANY, looping = false, seed = 3,
        lifetimeMin = 100f, lifetimeMax = 100f, speedMin = 0f, speedMax = 0.01f, startSize = 0.2f, endSize = 0.2f,
        startColor = Vector4f(1f, 1f, 1f, 0.5f), endColor = Vector4f(1f, 1f, 1f, 0.5f),
    ).apply { boxSize.set(8f, 3f, 6f) }

    private fun Engine.stage(
        hour: Float, emitter: ParticleEmitter, at: Vector3f, extras: Engine.(Scene) -> Unit = {},
    ): Scene {
        val scene = Scene("Lit particles")
        scene.addComponent(
            EnvironmentComponent(renderFog = false, skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)),
        )
        scene.addComponent(DayNightCycleComponent(timeOfDay = hour))
        SceneCamera.addDefault(SceneSun.addDefaults(scene))
        if (hour == NIGHT) scene.requireComponent<EnvironmentComponent>().skyExposure = 0.05f
        box(scene, Vector3f(0f, -0.5f, 0f), Vector3f(30f, 0.5f, 30f))
        extras(scene)
        scene.addChild(GameObject("Emitter").addComponent(Transform(at)).addComponent(emitter))
        sceneManager.openScene(scene)
        if (sceneManager.currentScene !== scene) sceneManager.switchScene(scene)
        look(Vector3f(0f, 1.8f, 6f), Vector3f(0f, 1.2f, 0f))
        val particles = checkNotNull(systemManager.getSystem<ParticleSystem>()) { "no particle system" }
        particles.enabled = true
        update(0f)
        scene.isRunning = true
        repeat(120) { particles.update(1f / 60f) }
        scene.isRunning = false
        particles.enabled = false
        check(emitter.runtime.pool.count > 0) { "no live particles" }
        return scene
    }

    private fun Engine.box(scene: Scene, at: Vector3f, halfSize: Vector3f) {
        val cube = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        val material = Material(baseColor = Vector4f(0.92f, 0.94f, 0.97f, 1f), roughnessFactor = 0.95f)
        val transform = Transform(at).apply { scale.set(halfSize) }
        scene.addChild(GameObject("Box").addComponent(transform).addComponent(RenderComponent(cube, material)))
    }

    private fun lamp(scene: Scene, at: Vector3f, color: Vector3f, intensity: Float) {
        val light = PointLightComponent(color = color, intensity = intensity)
        scene.addChild(GameObject("Lamp").addComponent(Transform(at)).addComponent(light))
    }

    private fun view(name: String, setup: Engine.() -> Unit) =
        ParityView(name, BackendParityHarness.MAIN, { it in PASSES }) { it.setup() }

    private val puffs = listOf(
        view(DAY_OFF) { stage(NOON, puff(false), HIGH) },
        view(DAY_ON) { stage(NOON, puff(true), HIGH) },
        view(NIGHT_OFF) { stage(NIGHT, puff(false), HIGH) },
        view(NIGHT_ON) { stage(NIGHT, puff(true), HIGH) },
        view(NIGHT_LAMP) {
            stage(NIGHT, puff(true), HIGH) { lamp(it, Vector3f(1.5f, 2.2f, 1.5f), Vector3f(1f, 0.05f, 0.05f), 6f) }
        },
        view(SHADE) { stage(NOON, puff(true), HIGH) { box(it, Vector3f(0f, 4.5f, 0f), Vector3f(6f, 0.1f, 6f)) } },
    )

    private val onGround = listOf(NOON to "day", NIGHT to "night").flatMap { (hour, time) ->
        listOf(1, 2).map { view("ground-$time-$it") { stage(hour, puff(true, it.toFloat()), LOW) } }
    }

    private val pictures = listOf(NOON to "day", NIGHT to "night").flatMap { (hour, time) ->
        listOf(false to "off", true to "on").map { (lit, setting) ->
            view("powder-$time-$setting") { stage(hour, powder(lit), Vector3f(0f, 0.7f, 0f)) }
        } + view("powder-$time-bright") { stage(hour, powder(true, 2f), Vector3f(0f, 0.7f, 0f)) }
    }

    private val views = puffs + onGround + pictures

    private val cost = view("cost") {
        val scene = stage(NOON, many(), HIGH) { scene ->
            repeat(LAMPS) {
                val angle = it * 2 * Math.PI.toFloat() / LAMPS
                lamp(scene, Vector3f(3f * cos(angle), 2.5f, 3f * sin(angle)), Vector3f(1f, 0.6f, 0.3f), 2f)
            }
        }
        resizeFrameBuffer(1920, 1080)
        val emitter = scene.children
            .firstNotNullOf { go -> go.components.firstNotNullOfOrNull { it as? ParticleEmitter } }
        assertEquals(MANY, emitter.runtime.pool.count)
        val pass = renderer.renderGraph.getAllPasses().filterIsInstance<ParticlePass>().single()
        val gpu = mapOf(false to ArrayList<Long>(), true to ArrayList())
        val cpu = mapOf(false to ArrayList<Long>(), true to ArrayList())
        repeat(14) { batch ->
            for (lit in listOf(false, true)) {
                emitter.lit = lit
                repeat(40) {
                    update(0f)
                    if (batch > 3 && it > 9) {
                        gpu.getValue(lit) += pass.gpuTimeNs
                        cpu.getValue(lit) += pass.executionTimeNs
                    }
                }
            }
        }
        fun median(times: List<Long>?) = checkNotNull(times).sorted()[times.size / 2] / 1e6
        println(
            "Lit particles at 1920x1080, $MANY particles, sun shadows, $LAMPS lamps: ".plus(
                "GPU %.3f ms off, %.3f ms on; CPU %.3f ms off, %.3f ms on",
            )
                .format(median(gpu[false]), median(gpu[true]), median(cpu[false]), median(cpu[true])),
        )
        costMs = median(gpu[true]) - median(gpu[false])
        resizeFrameBuffer(WIDTH, HEIGHT)
    }
    private var costMs = Double.NaN

    @Test
    fun Emitter_AtNight_DarkensOnlyWhenLit_OnVulkanAsOnOpenGl() {
        val before = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/ren159-vulkan"), WIDTH, HEIGHT)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val vulkan = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        val (report, failures) = harness.compare("Lit particles", views, gl, vulkan) { BackendParityHarness.TOLERANCE }
        assertLight("OpenGL", gl)
        assertLight("Vulkan", vulkan)
        assertTrue(failures.isEmpty(), report)
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    @Test
    fun Emitter_AtNight_DarkensOnlyWhenLit_OnGlesAsOnOpenGl() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        val harness = BackendParityHarness(File("build/ren159-gles"), WIDTH, HEIGHT, candidate = "OpenGL ES")
        val gl = harness.renderAll({ OpenGlDevice.create(allowBlockCompression = false) }, gl = true, views)
        val create = {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi)
        }
        val gles = harness.renderAll(create, gl = false, views, contextHints = GlesTestContext::hints)
        val (report, failures) = harness.compare("Lit particles", views, gl, gles) { BackendParityHarness.TOLERANCE }
        assertLight("OpenGL", gl)
        assertLight("OpenGL ES", gles)
        assertTrue(failures.isEmpty(), report)
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
    }

    @Test
    fun Light_On5000Particles_CostsLittle() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren159-cost"), WIDTH, HEIGHT)
        harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(cost))
        assertTrue(costMs < MAX_COST_MS, "$costMs ms")
    }

    private fun assertLight(backend: String, frames: Map<String, ByteArray>) {
        val colors = puffs.associate { it.name to puffColor(frames.getValue(it.name)) }
        println("Lit particles $backend: $colors")
        val white = listOf(255, 255, 255)
        assertEquals(white, colors[DAY_OFF], "$backend: off by day")
        assertEquals(white, colors[NIGHT_OFF], "$backend: off at night")
        val (day, night) = listOf(DAY_ON, NIGHT_ON).map { colors.getValue(it) }
        val (lamp, shade) = listOf(NIGHT_LAMP, SHADE).map { colors.getValue(it) }
        assertTrue(day.min() > 150, "$backend: day $day")
        assertTrue(night[0] < day[0] / 2, "$backend: night $night, day $day")
        assertTrue(lamp[0] > night[0] + 60 && lamp[0] > lamp[2] + 40, "$backend: red lamp $lamp, without $night")
        assertTrue(shade[0] < day[0] - 10, "$backend: under a roof $shade, in the sun $day")
        assertBrightness(backend, frames)
    }

    private fun assertBrightness(backend: String, frames: Map<String, ByteArray>) {
        fun puffAndGround(view: String): Pair<Int, Int> {
            val frame = frames.getValue(view)
            fun at(x: Int) = pixel(frame, x, HEIGHT / 2 - 30).min()
            return at(WIDTH / 2) to at(WIDTH * 3 / 4)
        }
        val seen = onGround.associate { it.name to puffAndGround(it.name) }
        println("Lit particles on white ground, puff to ground, $backend: $seen")
        val (dayPuff, dayGround) = seen.getValue("ground-day-2")
        val (nightPuff, nightGround) = seen.getValue("ground-night-2")
        assertTrue(dayPuff > dayGround + 10, "$backend: at 2 by day $seen")
        assertTrue(seen.getValue("ground-day-1").first < dayPuff - 10, "$backend: at 1 by day $seen")
        assertTrue(nightPuff < dayGround - 60, "$backend: at 2 by night $seen")
        assertTrue(nightPuff > nightGround, "$backend: at 2 on the dark ground $seen")
    }

    private fun puffColor(frame: ByteArray): List<Int> {
        return pixel(frame, WIDTH / 2, HEIGHT * 5 / 8)
    }

    private fun pixel(frame: ByteArray, x: Int, y: Int): List<Int> {
        val at = (y * WIDTH + x) * 4
        return List(3) { frame[at + it].toInt() and 255 }
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val NOON = 12f
        const val NIGHT = 0f
        const val MANY = 5000
        const val LAMPS = 6
        const val DAY_OFF = "puff-day-off"
        const val DAY_ON = "puff-day-on"
        const val NIGHT_OFF = "puff-night-off"
        const val NIGHT_ON = "puff-night-on"
        const val NIGHT_LAMP = "puff-night-lamp-on"
        const val SHADE = "puff-shade-on"
        const val MAX_COST_MS = 1.0
        val HIGH = Vector3f(0f, 1.8f, 0f)
        val LOW = Vector3f(0f, 0.9f, 0f)
        val PASSES = setOf("ShadowPass", "GeometryPass", "TransparentPass", "ParticlePass")
    }
}
