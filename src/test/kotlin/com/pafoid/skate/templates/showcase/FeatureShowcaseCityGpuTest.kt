package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.assetimport.osm.CityMaterial
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * The showcase city as the template creates it: in the overview's background behind the island, and textured at
 * street level. Writes `build/showcase-city/{overview,overview-without-city,street,street-untextured}.png`.
 */
@GpuTest
class FeatureShowcaseCityGpuTest {
    private val dir = File("build/showcase-city").absoluteFile.also { it.mkdirs() }

    private fun Engine.city() = sceneManager.currentScene!!.findFirstByName(FeatureShowcase.CITY)!!

    private fun Engine.hideWindows() {
        city().getAllChildren().filter { it.name in WINDOW_PARTS }.forEach { it.isEnabled = false }
    }

    private fun Engine.lookUpTheStreet() {
        val x = FeatureShowcase.CITY_CAUSEWAY_X
        val south = FeatureShowcase.CITY_CENTER.z + FeatureShowcase.CITY_HALF_DEPTH
        look(Vector3f(x, 1.7f, south + 6f), Vector3f(x, 1.2f, south - 15f))
    }

    @Test
    fun TheCity_StandsInTheOverviewBackground_AndIsTexturedAtStreetLevel() {
        assumeTrue(glfwInit(), "no GLFW")
        val all = { _: String -> true }
        val geometry = { pass: String -> pass == "GeometryPass" }
        val views = listOf(
            ParityView("overview", SHOWCASE, all) { it.focus(FeatureShowcase.overviewTarget()) },
            ParityView("overview-without-city", SHOWCASE, all) { it.city().isEnabled = false; it.focus(FeatureShowcase.overviewTarget()) },
            ParityView("street", SHOWCASE, geometry) {
                it.city().isEnabled = true
                it.hideWindows()
                it.lookUpTheStreet()
            },
            ParityView("street-untextured", SHOWCASE, geometry) { e ->
                e.city().getAllChildren().mapNotNull { it.getComponent<RenderComponent>()?.material }.forEach { it.baseColorTexture = null }
                e.hideWindows()
                e.lookUpTheStreet()
            },
        )
        val harness = BackendParityHarness(dir)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        frames.forEach { (name, f) -> harness.png(name, f) }

        val changed = changedShare(frames.getValue("overview"), frames.getValue("overview-without-city"))
        println("Showcase city: %.1f%% of the overview changes with the city".format(100 * changed))
        assertTrue(changed > 0.02, "the city shows in the overview's background: ${100 * changed}% of the pixels")

        val textured = detail(frames.getValue("street"))
        val flat = detail(frames.getValue("street-untextured"))
        println("Showcase city: street detail %.2f textured, %.2f untextured".format(textured, flat))
        assertTrue(textured > flat * 3 && textured - flat > 0.15, "the street view shows the city's textures: $textured vs $flat untextured")
    }

    /** Share of pixels whose colour differs by more than 8 on some channel. */
    private fun changedShare(a: ByteArray, b: ByteArray): Double {
        var n = 0
        for (p in 0 until W * H) if ((0..2).any { c -> abs((a[p * 4 + c].toInt() and 255) - (b[p * 4 + c].toInt() and 255)) > 8 }) n++
        return n.toDouble() / (W * H)
    }

    /** Mean luma step between horizontal neighbours over the frame: shading alone changes slowly, a texture does not. */
    private fun detail(f: ByteArray): Double {
        fun luma(o: Int) = 0.2126 * (f[o].toInt() and 255) + 0.7152 * (f[o + 1].toInt() and 255) + 0.0722 * (f[o + 2].toInt() and 255)
        var sum = 0.0; var n = 0
        for (y in 0 until H) for (x in 0 until W - 1) {
            val o = (y * W + x) * 4
            sum += abs(luma(o) - luma(o + 4)); n++
        }
        return sum / n
    }

    private companion object {
        const val W = 1280
        const val H = 720
        val WINDOW_PARTS = setOf(CityMaterial.GLASS.id, CityMaterial.INTERIOR.id)
    }
}
