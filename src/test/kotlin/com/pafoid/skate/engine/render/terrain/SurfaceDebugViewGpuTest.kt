package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.engine.render.rhi.vulkan.material
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * REN-60: the surface debug view tints the terrain by its layers' surfaces and meshes by their material's surface, on
 * the Feature Showcase's Terrain and Materials areas. The Hills' layers are all set to `water` (blue) and the textured
 * cube's material to `carpet` (crimson), so the tint is told apart from the scene's own colours by counting pixels
 * of that hue with the view off and on.
 */
@GpuTest
class SurfaceDebugViewGpuTest {
    private val all = { _: String -> true }

    private fun Engine.area(key: String) = focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == key }))

    private fun Engine.hills(): TerrainComponent =
        checkNotNull(sceneManager.currentScene?.findFirstByName(FeatureShowcase.TERRAIN)?.getComponent<TerrainComponent>()) { "no Hills" }

    private val views = listOf(
        ParityView("terrain-off", SHOWCASE, all) { e ->
            SurfaceDebugView.enabled = false
            val hills = e.hills()
            hills.layers.replaceAll { it.copy(surface = "water") }
            e.area("terrain")
        },
        ParityView("terrain-on", SHOWCASE, all) { SurfaceDebugView.enabled = true },
        ParityView("materials-off", SHOWCASE, all) { e ->
            SurfaceDebugView.enabled = false
            e.material("[Materials] Textured").surface = "carpet"
            e.area("materials")
        },
        ParityView("materials-on", SHOWCASE, all) { SurfaceDebugView.enabled = true },
    )

    @AfterEach
    fun reset() {
        SurfaceDebugView.enabled = false
    }

    @Test
    fun DebugView_TintsTheTerrainAndMeshes_InTheirSurfaceColours() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren60"), WIDTH, HEIGHT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val pixels = WIDTH * HEIGHT

        fun count(view: String, hue: (Int, Int, Int) -> Boolean): Int {
            val f = frames.getValue(view)
            var n = 0
            for (p in 0 until pixels) if (hue(f[p * 4].toInt() and 255, f[p * 4 + 1].toInt() and 255, f[p * 4 + 2].toInt() and 255)) n++
            return n
        }

        /** Mean (r, g, b) over a box around upright pixel ([cx], [cy]); frames are in GL row order (bottom first). */
        fun mean(view: String, cx: Int, cy: Int, half: Int = 15): List<Int> {
            val f = frames.getValue(view)
            val sum = IntArray(3)
            for (y in cy - half..cy + half) for (x in cx - half..cx + half) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                for (c in 0 until 3) sum[c] += f[o + c].toInt() and 255
            }
            return sum.map { it / ((2 * half + 1) * (2 * half + 1)) }
        }

        val blue = { r: Int, g: Int, b: Int -> b > r + 40 && b > g + 10 }
        val water = count("terrain-off", blue) to count("terrain-on", blue)
        // The textured cube sits at about (640, 315) of the upright 1280 x 720 Materials view
        val cube = mean("materials-off", CUBE_X, CUBE_Y) to mean("materials-on", CUBE_X, CUBE_Y)
        println("REN-60 blue pixels on the Terrain area (off, on): $water of $pixels; textured cube rgb (off, on): $cube")
        assertTrue(water.second - water.first > pixels / 20, "the Hills turn blue (water): $water")
        // Lit and fogged, carpet's crimson reads as a muted pink: red rises above green and blue, the cube was grey
        val (r0, g0, _) = cube.first
        val (r, g, b) = cube.second
        assertTrue(r0 < g0 + 10, "the cube was not red before: $cube")
        assertTrue(r - g > r0 - g0 + 30 && r > b, "the textured cube turns crimson (carpet): $cube")
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val CUBE_X = 640
        const val CUBE_Y = 315
    }
}
