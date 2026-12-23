package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.environment
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

@GpuTest
class GlesLargeCasterShadowGpuTest {
    private var content: GameObject? = null

    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private val views = buildList {
        for (light in Light.entries) for (casts in listOf(true, false)) {
            add(ParityView(name(light, casts), MAIN, { it in PASSES }) { it.stage(light, casts) })
        }
    }

    @Test
    fun HugeFloor_CastingShadows_IsLitAsOnOpenGl_WithoutDepthClamp() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        val harness = BackendParityHarness(OUT)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        gl.forEach { (name, frame) -> harness.png("gl-$name", frame) }
        val report = StringBuilder()
        val failures = ArrayList<String>()
        for (es30 in listOf(false, true)) {
            val backend = if (es30) "gles30" else "gles32"
            val es = gles(harness, es30)
            for (light in Light.entries) {
                val reference = darkened(gl, light)
                val share = darkened(es, light)
                val ok = reference in SHADOW_OF_THE_BOX && abs(share - reference) <= MAX_SHARE_OFF
                report.append("%s %s: %.4f of the frame darkened by the casters, OpenGL %.4f%s\n"
                    .format(backend, light, share, reference, if (ok) "" else "  <-- FAIL"))
                if (!ok) failures += "$backend $light"
            }
            for ((name, frame) in es) {
                harness.png("$backend-$name", frame)
                val diff = FrameDiff(gl.getValue(name), frame)
                report.append("%s %s: %s\n".format(backend, name, diff.summary()))
                if (!diff.meets(SAME)) failures += "$backend $name"
            }
        }
        println(report)
        assertTrue(failures.isEmpty(), "wrong shadows: $failures\n$report")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    private fun gles(harness: BackendParityHarness, es30: Boolean) = harness.renderAll(
        {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi, withoutExtensions = setOf(GlesFeatures.DEPTH_CLAMP), forceEs30 = es30)
        },
        gl = false, views, contextHints = GlesTestContext::hints,
    )

    private fun Engine.stage(light: Light, casts: Boolean) {
        val scene = checkNotNull(sceneManager.currentScene)
        content?.takeIf { it.parent === scene }?.let(scene::removeChild)
        val stage = GameObject("stage").addComponent(Transform())
        content = stage
        scene.children.filterNot { it.holds<CameraComponent>() }.forEach { it.isVisible = false }
        environment()?.renderFog = false
        scene.addChild(stage)
        val direction = Vector3f(-1f, -0.6f, -0.4f)
        val sun = checkNotNull(scene.children.firstNotNullOfOrNull { it.sun() }) { "no sun in the scene" }
        sun.enabled = light == Light.SUN
        sun.direction.set(direction)
        if (light == Light.SPOT) {
            val spot = SpotLightComponent(direction = direction, intensity = 60f, cutOff = 30f, outerCutOff = 35f)
            stage.put("spot", Vector3f(6f, 4f, 2.5f), spot)
        }
        box(stage, casts, Vector3f(FLOOR_OFF_CENTRE, -0.5f, 0f), Vector3f(FLOOR_SIZE, 1f, FLOOR_SIZE))
        box(stage, casts, Vector3f(0f, 1f, 0f), Vector3f(1f, 2f, 1f))
        look(Vector3f(0f, 6f, 10f), Vector3f(0f, 0f, 0f))
    }

    private fun Engine.box(stage: GameObject, casts: Boolean, at: Vector3f, size: Vector3f) {
        val material = Material(baseColor = Vector4f(0.5f, 0.5f, 0.5f, 1f), roughnessFactor = 0.9f)
        val render = RenderComponent(assetsManager.loadModel(EngineDefaults.Models.CUBE), material)
        render.castShadow = casts
        stage.put("box", at, render, Vector3f(size).div(CUBE_SIZE))
    }

    private inline fun <reified T : Component> GameObject.put(
        name: String, at: Vector3f, component: T, scale: Vector3f = Vector3f(1f),
    ) {
        val transform = Transform().apply { translation.set(at); this.scale.set(scale) }
        addChild(GameObject(name).addComponent(transform).addComponent(component))
    }

    private inline fun <reified T : Component> GameObject.holds(): Boolean =
        getComponent<T>() != null || children.any { it.getComponent<T>() != null }

    private fun GameObject.sun(): DirectionalLightComponent? =
        getComponent() ?: children.firstNotNullOfOrNull { it.getComponent<DirectionalLightComponent>() }

    private fun darkened(frames: Map<String, ByteArray>, light: Light): Double {
        val on = frames.getValue(name(light, true))
        val off = frames.getValue(name(light, false))
        val darker = (0 until on.size / 4).count { p -> green(off, p) - green(on, p) > ROUNDING }
        return darker.toDouble() / (on.size / 4)
    }

    private fun green(rgba: ByteArray, pixel: Int): Int = rgba[pixel * 4 + 1].toInt() and 0xFF

    private enum class Light { SUN, SPOT }

    private companion object {
        val OUT = File("build/and42")
        val PASSES = setOf("GeometryPass", "ShadowPass")
        val SAME = FrameDiff.Tolerance(0.05, 2, 0.999)
        val SHADOW_OF_THE_BOX = 0.002..0.2
        const val MAX_SHARE_OFF = 0.001
        const val ROUNDING = 6
        const val FLOOR_SIZE = 4000f
        const val FLOOR_OFF_CENTRE = 900f
        const val CUBE_SIZE = 2f

        fun name(light: Light, casts: Boolean) = "${light.name.lowercase()}-${if (casts) "casts" else "bare"}"
    }
}
