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
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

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
        val cube = mean("materials-off", CUBE_X, CUBE_Y) to mean("materials-on", CUBE_X, CUBE_Y)
        println("REN-60 blue pixels on the Terrain area (off, on): $water of $pixels; textured cube rgb (off, on): $cube")
        assertTrue(water.second - water.first > pixels / 40, "the Hills turn blue (water): $water")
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
