package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.render.renderer.passes.CloudCompositePass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.render.rhi.vulkan.outdoors
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class CloudCompositeGpuTest {
    private val passes = { pass: String -> pass in DRAWN_PASSES }
    private val eye = Vector3f(0f, 1.7f, 0f)
    private val target = Vector3f(0f, 5f, -20f)

    private val views = listOf(
        ParityView(OFF, MAIN, passes) { e ->
            e.outdoors().removeComponent<CloudLayerComponent>()
            e.look(eye, target)
        },
        ParityView(ON, MAIN, passes) { e ->
            val clouds = CloudLayerComponent(quality = CloudQuality.FLAT, coverage = 1f, density = 2f, seed = SEED)
            e.outdoors().addComponent(clouds)
            e.look(eye, target)
            settle(e)
        },
    )

    @Test
    fun FlatLayer_OpenGl_WhitensTheSkyOnly() {
        assumeTrue(glfwInit(), "no GLFW")
        check("gl", BackendParityHarness(File("build/ren136")).renderAll({ OpenGlDevice.create() }, gl = true, views))
    }

    @Test
    fun FlatLayer_GlesWithout3DTextures_WhitensTheSkyOnly() {
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        var device: RhiDevice? = null
        try {
            val frames = BackendParityHarness(File("build/ren136"), candidate = "OpenGL ES").renderAll(
                {
                    GlesTestContext.loadFunctions()
                    GlesDevice.create(LwjglGlesApi).also { device = it }
                },
                gl = false, views, contextHints = GlesTestContext::hints,
            )
            assertFalse(device?.caps?.texture3D ?: true, "GL ES reports no 3D textures")
            check("gles", frames)
        } finally {
            GlesTestContext.unloadFunctions()
            RhiContext.device = null
        }
    }

    @Test
    fun FlatLayer_Vulkan_WhitensTheSkyOnly() {
        val before = BackendParityHarness.assumeVulkan()
        val frames = BackendParityHarness(File("build/ren136")).renderAll({ VulkanDevice.create() }, gl = false, views)
        check("vulkan", frames)
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    private fun settle(engine: Engine) {
        val pass = engine.renderer.renderGraph.getAllPasses().filterIsInstance<CloudCompositePass>().single()
        repeat(SETTLE_FRAMES) {
            engine.update(0f)
            if (pass.drew && pass.textures.fade() >= 1f) return
            Thread.sleep(SETTLE_SLEEP_MS)
        }
        error("the cloud textures never became ready (tier ${pass.tier}, drew ${pass.drew})")
    }

    private fun check(backend: String, frames: Map<String, ByteArray>) {
        val off = frames.getValue(OFF)
        val on = frames.getValue(ON)
        val harness = BackendParityHarness(File("build/ren136"))
        harness.png("$backend-off", off)
        harness.png("$backend-on", on)

        val skyRows = (HEIGHT * 3 / 4) until HEIGHT
        var whiter = 0
        var sky = 0
        for (y in skyRows) for (x in 0 until WIDTH) {
            val i = (y * WIDTH + x) * 4
            sky++
            if (brightness(on, i) > brightness(off, i) + 15 && saturation(on, i) < saturation(off, i) - 0.05f) whiter++
        }
        val groundRows = 0 until HEIGHT * 15 / 100
        var changed = 0
        var ground = 0
        for (y in groundRows) for (x in 0 until WIDTH) {
            val i = (y * WIDTH + x) * 4
            ground++
            if ((0..2).any { abs(byte(on, i + it) - byte(off, i + it)) > 2 }) changed++
        }
        println("REN-136 $backend: ${100 * whiter / sky}% of the upper sky whiter, $changed/$ground ground changed")
        assertTrue(whiter > sky / 4, "$backend: only $whiter of $sky upper-sky pixels turned whiter")
        assertTrue(changed <= ground / 200, "$backend: $changed of $ground ground pixels changed under sky-only clouds")
    }

    private fun byte(rgba: ByteArray, i: Int) = rgba[i].toInt() and 0xFF

    private fun brightness(rgba: ByteArray, i: Int) = (byte(rgba, i) + byte(rgba, i + 1) + byte(rgba, i + 2)) / 3

    private fun saturation(rgba: ByteArray, i: Int): Float {
        val max = maxOf(byte(rgba, i), byte(rgba, i + 1), byte(rgba, i + 2))
        val min = minOf(byte(rgba, i), byte(rgba, i + 1), byte(rgba, i + 2))
        return if (max == 0) 0f else (max - min).toFloat() / max
    }
}

private val DRAWN_PASSES = setOf("GeometryPass", "TerrainPass", "CloudCompositePass")
private const val OFF = "clouds-off"
private const val ON = "clouds-on"
private const val WIDTH = 1280
private const val HEIGHT = 720
private const val SEED = 4242
private const val SETTLE_FRAMES = 400
private const val SETTLE_SLEEP_MS = 25L
