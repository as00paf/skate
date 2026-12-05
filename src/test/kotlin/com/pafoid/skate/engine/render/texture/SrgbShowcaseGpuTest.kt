package com.pafoid.skate.engine.render.texture

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.RhiBackend
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * REN-56: the Feature Showcase's three chart cubes (Materials area) carry the same colour chart imported as linear
 * data, as sRGB colour, and as compressed sRGB colour. Rendered with OpenGL (and Vulkan with `SKATE_RHI=vulkan`):
 * - the textures load in the formats their `.meta` asks for (RGBA8, SRGBA8, block compressed sRGB);
 * - the sRGB cube is clearly darker than the linear one (the chart is decoded to linear before shading), and the
 *   compressed one looks like the sRGB one;
 * - both backends agree. Writes `build/ren56/chart-<label>-{gl,vulkan,diff}.png`.
 */
@GpuTest
class SrgbShowcaseGpuTest {
    private val labels = FeatureShowcase.CHART_IMPORTS.map { it.first }
    private val formats = HashMap<String, String>()
    private val faces = HashMap<String, Pair<Int, Int>>()

    /** One view per cube, the camera at the same offset from each, so the chart face covers the same pixels. */
    private val views = labels.map { label -> ParityView("chart-$label", SHOWCASE, { it == "GeometryPass" }) { e -> setup(e, label) } }

    private fun setup(e: Engine, label: String) {
        val go = e.find("[Materials] $label Texture")
        val centre = go.getComponent<Transform>()!!.translation
        e.look(Vector3f(centre).add(0f, 0.3f, 2.2f), Vector3f(centre))
        e.update(1f / 60f) // texture loaded and camera matrices for the projection below
        val rhi = checkNotNull(go.getComponent<RenderComponent>()?.material?.baseColorTexture?.rhi) { "$label has no texture" }
        formats[label] = "${rhi.desc.format}${if (rhi.isBlockCompressed) " (block compressed)" else ""}"
        // Middle of the cube's front face (+Z, the chart), in pixels of the GL-order frame
        val camera = e.cameraManager.camera
        val p = Vector4f(Vector3f(centre).add(0f, 0f, 0.23f), 1f)
        camera.view.transform(p)
        camera.projection.transform(p)
        faces[label] = ((p.x / p.w * 0.5f + 0.5f) * W).toInt() to ((p.y / p.w * 0.5f + 0.5f) * H).toInt()
    }

    @Test
    fun ShowcaseCharts_SrgbIsDecoded_CompressedMatches_BackendsAgree() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren56"), W, H)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val failures = ArrayList<String>()
        check("gl", gl, failures)
        if (RhiBackend.selected() == RhiBackend.VULKAN && runCatching { VulkanDevice.create().close() }.isSuccess) {
            val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
            check("vulkan", vk, failures)
            val (_, outside) = harness.compare("REN-56 charts, OpenGL vs Vulkan", views, gl, vk) {
                FrameDiff.Tolerance(maxMean = 3.0, channel = 8, minShareWithin = 0.97)
            }
            if (outside.isNotEmpty()) failures += "OpenGL and Vulkan frames differ"
        } else {
            println("REN-56: Vulkan half skipped (set SKATE_RHI=vulkan)")
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    private fun check(backend: String, frames: Map<String, ByteArray>, failures: MutableList<String>) {
        fun frame(label: String) = frames.getValue("chart-$label")
        val means = labels.associateWith { mean(frame(it), faces.getValue(it)) }
        // The windows must be on the charts (steps and tints), not on whatever stands in front of them
        labels.forEach { label ->
            val spread = spread(frame(label), faces.getValue(label))
            if (spread < 5) failures += "$backend: the $label window is not on a chart (luminance spread %.1f)".format(spread)
        }
        println("REN-56 %-6s formats %s, face brightness %s".format(backend, formats, means.mapValues { "%.1f".format(it.value) }))
        if (!formats.getValue("Linear").startsWith("RGBA8")) failures += "$backend: linear chart loaded as ${formats["Linear"]}"
        if (!formats.getValue("sRGB").startsWith("SRGBA8")) failures += "$backend: sRGB chart loaded as ${formats["sRGB"]}"
        if (formats.getValue("Compressed") != "COMPRESSED_SRGBA (block compressed)") failures += "$backend: compressed chart loaded as ${formats["Compressed"]}"
        val linear = means.getValue("Linear")
        val srgb = means.getValue("sRGB")
        val compressed = means.getValue("Compressed")
        if (linear - srgb < 15) failures += "$backend: sRGB chart (%.1f) is not darker than the linear one (%.1f)".format(srgb, linear)
        if (abs(compressed - srgb) > 6) failures += "$backend: compressed chart (%.1f) differs from the sRGB one (%.1f)".format(compressed, srgb)
    }

    /** Luminance (mean of RGB) of every pixel of the 101x101 window centred on [at] (inside the chart face). */
    private fun window(frame: ByteArray, at: Pair<Int, Int>): List<Double> {
        val out = ArrayList<Double>()
        for (y in at.second - 50..at.second + 50) for (x in at.first - 50..at.first + 50) {
            if (x !in 0 until W || y !in 0 until H) continue
            val p = (y * W + x) * 4
            out += (0..2).sumOf { frame[p + it].toInt() and 0xFF }.toDouble() / 3
        }
        return out
    }

    private fun mean(frame: ByteArray, at: Pair<Int, Int>) = window(frame, at).average()

    /** Standard deviation of the window's luminance: the chart's grey steps and hues spread it, a plain surface does not. */
    private fun spread(frame: ByteArray, at: Pair<Int, Int>): Double {
        val values = window(frame, at)
        val mean = values.average()
        return kotlin.math.sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
    }

    private companion object {
        const val W = 1280
        const val H = 720
    }
}
