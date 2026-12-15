package com.pafoid.skate.engine.render.shadow

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * The showcase's spot and point lights must cast shadows in the Shadows area at the default quality (MEDIUM,
 * 12 local layers). Sun shadows are off in every view, so a pixel that changes with the shadow pass on can only come
 * from a local shadow map. Writes `build/ren100/`.
 */
@GpuTest
class LocalShadowGpuTest {
    private val out = File("build/ren100").apply { mkdirs() }
    private val savedQuality = ShadowSettings.quality

    @AfterEach
    fun tearDown() {
        ShadowSettings.quality = savedQuality
        RhiContext.device = null
    }

    private fun only(spot: Boolean, point: Boolean): (Engine) -> Unit = { e ->
        e.focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "shadows" }))
        SceneSun.of(checkNotNull(e.sceneManager.currentScene))!!.castShadows = false
        e.find("[Shadows] Spot").getComponent<SpotLightComponent>()!!.enabled = spot
        e.find("[Shadows] Point").getComponent<PointLightComponent>()!!.enabled = point
    }

    private val withShadows: (String) -> Boolean = { it == "GeometryPass" || it == "ShadowPass" }
    private val without: (String) -> Boolean = { it == "GeometryPass" }

    @Test
    fun SpotAndPointShadows_ShadowPassOnVsOff_DarkenTheShadowsArea() {
        assumeTrue(glfwInit(), "no GLFW")
        ShadowSettings.quality = ShadowQualityLevel.DEFAULT
        val views = listOf(
            ParityView("spot-on", SHOWCASE, withShadows, only(spot = true, point = false)),
            ParityView("spot-off", SHOWCASE, without, only(spot = true, point = false)),
            ParityView("point-on", SHOWCASE, withShadows, only(spot = false, point = true)),
            ParityView("point-off", SHOWCASE, without, only(spot = false, point = true)),
        )
        val harness = BackendParityHarness(out)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)

        val report = StringBuilder("Local shadows in the showcase Shadows area, shadow pass on vs off, sun shadows off\n")
        val failures = ArrayList<String>()
        for (light in listOf("spot", "point")) {
            val on = frames.getValue("$light-on")
            val off = frames.getValue("$light-off")
            harness.png("$light-on", on)
            harness.png("$light-off", off)
            val (changed, darker) = shadowShare(on, off)
            val ok = changed >= MIN_SHADOWED && changed <= MAX_SHADOWED && darker >= MIN_DARKER
            report.append("%-6s changed %.4f of the frame, %.3f of them darker%s\n"
                .format(light, changed, darker, if (ok) "" else "  <-- FAIL"))
            if (!ok) failures += light
        }
        println(report)
        File(out, "report.txt").writeText(report.toString())
        assertTrue(failures.isEmpty(), "local shadows missing or everywhere: $failures\n$report")
    }

    /** Share of pixels that changed by more than a rounding step, and the share of those that got darker. */
    private fun shadowShare(on: ByteArray, off: ByteArray): Pair<Double, Double> {
        var changed = 0
        var darker = 0
        for (p in 0 until on.size / 4) {
            val a = luma(on, p)
            val b = luma(off, p)
            if (abs(a - b) > 6) {
                changed++
                if (a < b) darker++
            }
        }
        return changed.toDouble() / (on.size / 4) to if (changed == 0) 0.0 else darker.toDouble() / changed
    }

    private fun luma(rgba: ByteArray, p: Int): Int =
        ((rgba[p * 4].toInt() and 0xFF) * 3 + (rgba[p * 4 + 1].toInt() and 0xFF) * 6 + (rgba[p * 4 + 2].toInt() and 0xFF)) / 10

    private companion object {
        const val SHOWCASE = FeatureShowcase.SCENE_NAME
        const val MIN_SHADOWED = 0.001 // the spot is straight above the sphere: a small ellipse (0.18%)
        const val MAX_SHADOWED = 0.5
        const val MIN_DARKER = 0.9
    }
}
