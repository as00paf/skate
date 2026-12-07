package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * REN-61 (REN-44 §10 GPU): trails pressed into the Showcase Hills (all layers set to sand) darken the ground under the
 * camera; after the camera leaves (the deformation field scrolls entirely away) and comes back, the field is filled
 * again from the trail store and the trails look the same.
 */
@GpuTest
class TrailFieldGpuTest {
    private val all = { _: String -> true }

    private fun Engine.area() = focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "terrain" }))

    private fun Engine.hills() = checkNotNull(sceneManager.currentScene?.findFirstByName(FeatureShowcase.TERRAIN)) { "no Hills" }

    private val views = listOf(
        ParityView("before", SHOWCASE, all) { e ->
            val hills = e.hills().getComponent<TerrainComponent>()!!
            hills.layers.replaceAll { it.copy(surface = "sand") }
            e.area()
        },
        ParityView("trails", SHOWCASE, all) { e ->
            val go = e.hills()
            val hills = go.getComponent<TerrainComponent>()!!
            val p = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
            val queries = SurfaceQueries().apply { addTerrain(hills.runtime, hills.effectiveLayers(), p.x, p.y, p.z) }
            val half = minOf(hills.runtime.layout!!.half, 14f)
            // Wheel ruts every 0.5 m across the mound, as deep as sand goes
            var x = -half
            while (x <= half) {
                queries.stamp(p.x + x, p.z - half, p.x + x, p.z + half, 0.15f, 1f, TrailStampKind.FOOT)
                x += 0.5f
            }
        },
        ParityView("away", SHOWCASE, all) { e -> e.look(Vector3f(400f, 60f, 400f), Vector3f(400f, 0f, 380f)) },
        ParityView("back", SHOWCASE, all) { e -> e.area() },
    )

    @Test
    fun Trails_DarkenTheGround_AndLookTheSameAfterTheCameraLeavesAndComesBack() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren61"), WIDTH, HEIGHT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val pixels = WIDTH * HEIGHT
        // For a look by eye: build/ren61/<view>.png (upright)
        File("build/ren61").mkdirs()
        for ((name, f) in frames) {
            val image = java.awt.image.BufferedImage(WIDTH, HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
            }
            javax.imageio.ImageIO.write(image, "png", File("build/ren61/$name.png"))
        }

        fun luminance(f: ByteArray, p: Int) = (f[p * 4].toInt() and 255) + (f[p * 4 + 1].toInt() and 255) + (f[p * 4 + 2].toInt() and 255)
        fun darker(from: String, to: String): Int {
            val a = frames.getValue(from)
            val b = frames.getValue(to)
            var n = 0
            for (p in 0 until pixels) if (luminance(a, p) - luminance(b, p) > DARKER) n++
            return n
        }
        /** Of the pixels the trails darkened, the share that are darkened again after the camera came back. */
        fun kept(): Float {
            val before = frames.getValue("before")
            val trails = frames.getValue("trails")
            val back = frames.getValue("back")
            var darkened = 0
            var again = 0
            for (p in 0 until pixels) {
                if (luminance(before, p) - luminance(trails, p) <= DARKER) continue
                darkened++
                if (luminance(before, p) - luminance(back, p) > DARKER / 2) again++
            }
            return again.toFloat() / darkened.coerceAtLeast(1)
        }

        val trails = darker("before", "trails")
        val kept = kept()
        println("REN-61 pixels darker with trails: $trails of $pixels; share darkened again after leaving and coming back: $kept")
        assertTrue(trails > pixels / 100, "the ruts darken the sand: $trails")
        // Streaming may load other chunks meanwhile (their skirts shade differently): only the ruts are compared
        assertTrue(kept > 0.9f, "the field is refilled from the store, without seams or missing strips: $kept")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        /** Sum of r + g + b. */
        const val DARKER = 24
    }
}
