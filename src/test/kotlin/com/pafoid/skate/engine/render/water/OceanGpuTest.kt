package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * REN-39 (REN-29 task 19) on OpenGL: the OCEAN variants compile, and an island terrain away from MainScene's floor gets
 * a sea around it, while a basin stamped 6 m below sea level in its middle stays dry (only areas connected to the sea
 * flood). Writes `build/ren39/island-{dry,sea}.png`.
 */
@GpuTest
class OceanGpuTest {
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "TerrainPass" || pass == "WaterPass" }
    private val at = Vector3f(1000f, 0f, 0f)
    private val eye = Vector3f(1000f, 120f, 0.01f)
    private val dir = File("build/ren39").absoluteFile.also { it.mkdirs() }
    private var draws = -1

    private fun Engine.addIsland() {
        val scene = sceneManager.currentScene!!
        val terrain = TerrainComponent(
            sizeMetres = 128f, chunkQuads = 32, heightScaleMetres = 30f, recipe = TerrainPreset.ISLAND.recipe(),
            streaming = TerrainStreaming.OFF,
            stamps = mutableListOf(TerrainStamp(width = 20f, depth = 20f, y = -6f, mode = StampMode.LOWER_TO, falloff = 2f)),
        )
        scene.addChild(GameObject("Island").addComponent(Transform(Vector3f(at))).addComponent(terrain))
        update(1f / 60f) // TerrainSystem builds the chunks
    }

    private fun Engine.addOcean() {
        val scene = sceneManager.currentScene!!
        val ocean = OceanComponent(seaLevel = 0f)
        scene.addChild(GameObject("Ocean").addComponent(ocean))
        for (features in listOf(setOf(ShaderFeature.OCEAN), setOf(ShaderFeature.OCEAN, ShaderFeature.PICKING))) {
            assertNotNull(assetsManager.getShaderVariant(EngineDefaults.Shaders.WATER, features).rhi, "$features")
        }
        // The mask builds on a worker: wait for it, so the frame shows the shoreline
        ocean.runtime.refresh(ocean, OceanRuntime.findTerrain(scene), null)
        val mask = checkNotNull(ocean.runtime.awaitMask()) { "a mask over the terrain" }
        assertFalse(mask.isSea(at.x, at.z), "the basin is dry in the mask")
        assertTrue(mask.isSea(at.x + 70f, at.z), "the sea is around the island")
        renderer.renderResources.renderPasses.picking.renderNow(scene) // the OCEAN + PICKING variant draws
    }

    @Test
    fun IslandGetsASea_TheInlandBasinStaysDry() {
        assumeTrue(glfwInit(), "no GLFW")
        // One engine, in order: the island alone, then with the ocean, then a probe reading the ocean's draw count
        val views = listOf(
            ParityView("island-dry", MAIN, passes) { it.addIsland(); it.look(eye, at) },
            ParityView("island-sea", MAIN, passes) { it.addOcean(); it.look(eye, at) },
            ParityView("probe", MAIN, passes) { draws = it.renderer.renderResources.renderPasses.water.ocean.drawsIssued },
            // Task 12: 3 m under the open sea, beyond the island
            ParityView("under-ahead", MAIN, passes) { it.look(Vector3f(1150f, -3f, 0f), Vector3f(1250f, -3f, 0f)) },
            ParityView("under-up", MAIN, passes) { it.look(Vector3f(1150f, -3f, 0f), Vector3f(1150f, 10f, 0.01f)) },
        )
        val frames = BackendParityHarness(dir).renderAll({ OpenGlDevice.create() }, gl = true, views)
        val without = frames.getValue("island-dry")
        val with = frames.getValue("island-sea")
        for (name in listOf("island-dry", "island-sea", "under-ahead", "under-up")) write(frames.getValue(name), File(dir, "$name.png"))

        val edge = changed(without, with, 40, 360, 20)
        val basin = changed(without, with, 640, 360, 12)
        val shelf = changed(without, with, 220, 640, 10) // inside the terrain bounds, 3 m under the sea
        println("REN-39 ocean: open sea changed %.2f, shelf %.2f, inland basin %.2f, %d draws".format(edge, shelf, basin, draws))
        assertTrue(edge > 0.8, "the sea is drawn beyond the island")
        assertTrue(shelf > 0.5, "the sea covers the shallow shelf inside the terrain bounds (the mask texture samples sea there)")
        assertTrue(basin < 0.05, "the basin below sea level is not connected to the sea: it stays dry")
        assertTrue(draws in 1..33, "at most 8 rings × 4 quadrants + the skirt: $draws")

        // Under water: the whole view is the water's (blue) fog; looking up, Snell's window is brighter than the
        // totally reflecting surface around it
        val ahead = frames.getValue("under-ahead")
        val blue = (0 until 1280 * 720).count { p -> (ahead[p * 4 + 2].toInt() and 255) > (ahead[p * 4].toInt() and 255) }
        val up = frames.getValue("under-up")
        val window = luma(up, 640, 360, 20)
        val outside = luma(up, 60, 60, 20)
        println("REN-39 underwater: %.2f of the view is blue; looking up, window %.1f vs outside %.1f".format(blue / (1280.0 * 720), window, outside))
        assertTrue(blue > 1280 * 720 * 0.9, "under water the view is the water's colour")
        assertTrue(window > outside + 15, "Snell's window shows the bright world above")
    }

    /** Mean luma of a (2r+1)² box around (x, y) (GL rows, bottom first). */
    private fun luma(f: ByteArray, x: Int, y: Int, r: Int): Double {
        var sum = 0.0; var n = 0
        for (py in y - r..y + r) for (px in x - r..x + r) {
            val i = (py * 1280 + px) * 4
            sum += 0.2126 * (f[i].toInt() and 255) + 0.7152 * (f[i + 1].toInt() and 255) + 0.0722 * (f[i + 2].toInt() and 255)
            n++
        }
        return sum / n
    }

    private fun write(f: ByteArray, file: File) {
        val image = java.awt.image.BufferedImage(1280, 720, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 720) for (x in 0 until 1280) {
            val o = ((719 - y) * 1280 + x) * 4
            image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
        }
        javax.imageio.ImageIO.write(image, "png", file)
    }

    /** Share of pixels in a (2r+1)² box around (x, y) (GL rows, bottom first) whose RGB moved by more than 6. */
    private fun changed(a: ByteArray, b: ByteArray, x: Int, y: Int, r: Int): Double {
        var n = 0
        var moved = 0
        for (py in y - r..y + r) for (px in x - r..x + r) {
            val i = (py * 1280 + px) * 4
            val d = (0..2).maxOf { c -> abs((a[i + c].toInt() and 255) - (b[i + c].toInt() and 255)) }
            n++
            if (d > 6) moved++
        }
        return moved.toDouble() / n
    }
}
