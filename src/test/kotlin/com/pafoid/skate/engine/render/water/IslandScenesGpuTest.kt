package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.templates.BigIslandTemplate
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

private const val WIDTH = 1280
private const val HEIGHT = 720

/**
 * REN-84: the Big Island and the Feature Showcase island's sea, from several viewpoints, with every pass on. Each view
 * waits until the set of resident terrain chunks and the shore mask are stable before it is captured. The showcase's
 * shallow shelf carries no sheet of surf, its island no self-shadow blotches, and Big Island's distant sea neither aliases into moire nor cracks between
 * clipmap rings. Writes `build/ren84/<view>.png`.
 */
@GpuTest
class IslandScenesGpuTest {
    private val out = File("build/ren84").absoluteFile
    private val all = { _: String -> true }

    private fun Engine.settle(eye: Vector3f, at: Vector3f) {
        look(eye, at)
        val scene = sceneManager.currentScene!!
        val terrains = scene.children.mapNotNull { it.getComponent<TerrainComponent>() }
        var last = emptySet<Long>()
        var stable = 0
        for (frame in 0 until 900) {
            update(1f / 60f)
            val resident = terrains.flatMap { t -> t.runtime.chunks.map { (it.cx.toLong() shl 32) or (it.cz.toLong() and 0xffffffffL) } }.toSet()
            stable = if (resident == last) stable + 1 else 0
            last = resident
            if (stable >= 30) break
            Thread.sleep(4)
        }
        scene.children.mapNotNull { it.getComponent<OceanComponent>() }.forEach { it.runtime.awaitMask() }
        repeat(5) { update(1f / 60f) }
    }

    private fun Engine.openBigIsland() {
        val island = BigIslandTemplate.island(prefabsGenerator)
        sceneManager.openScene(island)
        sceneManager.switchScene(island)
    }

    /** A view [clearance] m above the island's ground at [eye] (x, z), looking at [at]; [passes] drawn. */
    private fun bigIsland(name: String, eye: Vector3f, clearance: Float, at: Vector3f, passes: (String) -> Boolean = all) =
        ParityView(name, BigIslandTemplate.SCENE_NAME, passes) { engine ->
            val terrain = engine.find(BigIslandTemplate.TERRAIN).getComponent<TerrainComponent>()!!
            repeat(2) { engine.update(1f / 60f) }
            val ground = terrain.runtime.awaitOverview()!!.heightAt(eye.x, eye.z)
            engine.settle(Vector3f(eye.x, maxOf(ground, 0f) + clearance, eye.z), at)
        }

    private fun showcase(name: String, eye: Vector3f, at: Vector3f) =
        ParityView(name, BackendParityHarness.SHOWCASE, all) { it.settle(eye, at) }

    /** Share of pixels in the top-down box [x0, x1) × [y0, y1) whose every channel is above [min]: foam is pale. */
    private fun pale(rgba: ByteArray, x0: Int, y0: Int, x1: Int, y1: Int, min: Int = 150): Double {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            if ((0 until 3).all { (rgba[o + it].toInt() and 0xff) > min }) n++
        }
        return n.toDouble() / ((x1 - x0) * (y1 - y0))
    }

    /** Share of pixels in the top-down box that [shadowed] draws darker than [unshadowed] by more than 12 of 255. */
    private fun darkened(shadowed: ByteArray, unshadowed: ByteArray, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var n = 0
        for (y in y0 until y1) for (x in x0 until x1) {
            val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            val d = (0 until 3).sumOf { (unshadowed[o + it].toInt() and 0xff) - (shadowed[o + it].toInt() and 0xff) } / 3
            if (d > 12) n++
        }
        return n.toDouble() / ((x1 - x0) * (y1 - y0))
    }

    /** Mean luminance step to the right and down neighbours in the top-down box: aliasing and cracks are rough. */
    private fun roughness(rgba: ByteArray, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        fun l(x: Int, y: Int): Double {
            val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
            return 0.299 * (rgba[o].toInt() and 0xff) + 0.587 * (rgba[o + 1].toInt() and 0xff) + 0.114 * (rgba[o + 2].toInt() and 0xff)
        }
        var sum = 0.0
        for (y in y0 until y1 - 1) for (x in x0 until x1 - 1) sum += abs(l(x, y) - l(x + 1, y)) + abs(l(x, y) - l(x, y + 1))
        return sum / ((x1 - x0 - 1) * (y1 - y0 - 1))
    }

    @Test
    fun ShowcaseSea_HasNoFoamSheet_BigIslandSea_HasNoCracksOrMoire() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(out, WIDTH, HEIGHT)
        val island = FeatureShowcase.ISLAND_CENTER
        val showcaseViews = listOf(
            showcase("showcase-island-front", Vector3f(0f, 8f, -30f), Vector3f(island)),
            showcase("showcase-island-high", Vector3f(40f, 45f, -40f), Vector3f(island)),
            showcase("showcase-sea-low", Vector3f(70f, 1.5f, -60f), Vector3f(0f, -1f, -100f)),
            showcase("showcase-sea-side", Vector3f(-70f, 6f, -40f), Vector3f(0f, -1f, -84f)),
            // The same view without shadows: the sun lights the island's slopes facing it, so they carry no shadow
            ParityView("showcase-island-front-unshadowed", BackendParityHarness.SHOWCASE, { it != "ShadowPass" }) {
                it.settle(Vector3f(0f, 8f, -30f), Vector3f(island))
            },
        )
        val shots = harness.renderAll({ OpenGlDevice.create() }, gl = true, showcaseViews)
        shots.forEach { (name, rgba) -> harness.png(name, rgba) }
        val p = Vector3f(BigIslandTemplate.PLATEAU_X, BigIslandTemplate.PLATEAU_HEIGHT, BigIslandTemplate.PLATEAU_Z)
        val start = BigIslandTemplate.startView()
        val sea = Vector3f(300f, 0f, 2300f)
        val towardsIsland = Vector3f(0f, 0f, 1500f)
        val islandViews = listOf(
            bigIsland("bigisland-start", Vector3f(start.position), 28f, Vector3f(p)),
            bigIsland("bigisland-plateau", Vector3f(p.x, 0f, p.z + 60f), 50f, Vector3f(p)),
            bigIsland("bigisland-high", Vector3f(0f, 0f, 1600f), 600f, Vector3f(0f, 0f, 0f)),
            bigIsland("bigisland-coast", Vector3f(0f, 0f, 1900f), 40f, Vector3f(0f, 0f, 1400f)),
            bigIsland("bigisland-ridge", Vector3f(-600f, 0f, 800f), 60f, Vector3f(600f, 0f, 0f)),
            bigIsland("bigisland-sea", sea, 10f, towardsIsland),
            // The sea alone: a crack between two clipmap rings shows the sky
            bigIsland("bigisland-sea-only", sea, 10f, towardsIsland) { it != "TerrainPass" },
        )
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, islandViews) { it.openBigIsland() }
        frames.forEach { (name, rgba) -> harness.png(name, rgba) }

        // Before REN-84: 25 % and 7 % (surf over the whole shelf, up to the terrain's square edge); after: 7 % and 1 %
        val sheet = pale(shots.getValue("showcase-sea-side"), 390, 430, 940, HEIGHT)
        assertTrue(sheet < 0.12, "showcase sea-side: $sheet of the sea is foam")
        val fromAbove = pale(shots.getValue("showcase-island-high"), 390, 100, 940, 390)
        assertTrue(fromAbove < 0.04, "showcase island from above: $fromAbove of the frame is foam")
        // Before REN-84: 0.6 % (the terrain cast its shadow one LOD coarser than it drew and shadowed itself); after: 0
        val blotches = darkened(shots.getValue("showcase-island-front"), shots.getValue("showcase-island-front-unshadowed"), 390, 100, 940, 390)
        assertTrue(blotches < 0.001, "showcase island slopes: $blotches of the frame is self-shadowed")
        // Before REN-84: 23 to 25 (moire of the procedural ripples, ring cracks); after: 0.4 to 9
        val horizon = roughness(frames.getValue("bigisland-high"), 0, 178, WIDTH, 198)
        assertTrue(horizon < 6.0, "Big Island distant sea from 600 m: roughness $horizon")
        for (view in listOf("bigisland-sea", "bigisland-sea-only")) {
            val r = roughness(frames.getValue(view), 0, 410, WIDTH, 470)
            assertTrue(r < 15.0, "$view distant sea: roughness $r")
        }
    }
}
