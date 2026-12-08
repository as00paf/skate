package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

/**
 * REN-63 (REN-44 §4.3, §10 GPU): deep snow ruts on the Showcase Hills, seen low and close. With real trail geometry
 * (the 25 cm trail patch under the camera) the tracks sink into the ground; shading-only depth leaves the surface flat,
 * so the two frames differ along the ruts and their silhouettes.
 */
@GpuTest
class TrailPatchGpuTest {
    private val all = { _: String -> true }
    private var shadingNs = -1L
    private var geometryNs = -1L

    @AfterEach
    fun tearDown() { TerrainDebug.trailGeometry = true }

    private fun Engine.hills() = checkNotNull(sceneManager.currentScene?.findFirstByName(FeatureShowcase.TERRAIN)) { "no Hills" }

    /** Low over the mound's centre, looking along the ruts. */
    private fun Engine.closeUp() {
        val go = hills()
        val t = go.getComponent<TerrainComponent>()!!
        val p = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        // The first view's setup runs before the first frame: let the terrain build
        var frames = 0
        while (t.runtime.heightField == null && frames++ < 600) update(1f / 60f)
        val ground = checkNotNull(t.runtime.heightField) { "the Hills never built" }.heightAt(0f, -6f) + p.y
        look(Vector3f(p.x + 0.7f, ground + 1.4f, p.z - 6f), Vector3f(p.x, ground - 0.4f, p.z + 4f))
    }

    private val views = listOf(
        ParityView("snow", SHOWCASE, all) { e ->
            val hills = e.hills().getComponent<TerrainComponent>()!!
            // Let the showcase build first, then switch to snow: the rebuild that follows (debounced) must finish too
            var frames = 0
            while (hills.runtime.heightField == null && frames++ < 600) e.update(1f / 60f)
            hills.layers.replaceAll { it.copy(surface = "snow") }
            repeat(60) { e.update(1f / 60f) }
            TerrainDebug.trailGeometry = true
            e.closeUp()
        },
        ParityView("shading", SHOWCASE, all) { e ->
            val go = e.hills()
            val hills = go.getComponent<TerrainComponent>()!!
            val p = go.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
            val queries = SurfaceQueries().apply { addTerrain(hills.runtime, hills.effectiveLayers(), p.x, p.y, p.z) }
            // Two wheel ruts and a line of footprints, as deep as snow goes (12 cm)
            for (dx in listOf(-0.25f, 0.25f)) queries.stamp(p.x + dx, p.z - 8f, p.x + dx, p.z + 8f, 0.1f, 1f, TrailStampKind.WHEEL)
            var z = -6f
            while (z < 8f) { queries.stamp(p.x + 1.2f, p.z + z, 0.14f, 1f, TrailStampKind.FOOT); z += 0.7f }
            TerrainDebug.trailGeometry = false
            e.closeUp()
        },
        ParityView("geometry", SHOWCASE, all) { e ->
            e.closeUp()
            // REN-44 §9 budget: the TerrainPass GPU time with and without real depth, medians over many frames
            val pass = e.renderer.renderGraph.getAllPasses().first { it.name == "TerrainPass" }
            fun medianNs(geometry: Boolean): Long {
                TerrainDebug.trailGeometry = geometry
                repeat(10) { e.update(1f / 60f) }
                val samples = (0 until 60).map { e.update(1f / 60f); pass.gpuTimeNs }.filter { it > 0 }.sorted()
                return if (samples.isEmpty()) -1 else samples[samples.size / 2]
            }
            shadingNs = medianNs(false)
            geometryNs = medianNs(true)
        },
    )

    @Test
    fun DeepSnowTracks_SinkIntoTheGround_WithTheTrailPatch() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren63"), WIDTH, HEIGHT)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        File("build/ren63").mkdirs()
        for ((name, f) in frames) {
            val image = java.awt.image.BufferedImage(WIDTH, HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB)
            for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
                val o = ((HEIGHT - 1 - y) * WIDTH + x) * 4
                image.setRGB(x, y, ((f[o].toInt() and 255) shl 16) or ((f[o + 1].toInt() and 255) shl 8) or (f[o + 2].toInt() and 255))
            }
            javax.imageio.ImageIO.write(image, "png", File("build/ren63/$name.png"))
        }

        fun differing(a: String, b: String): Int {
            val fa = frames.getValue(a)
            val fb = frames.getValue(b)
            var n = 0
            for (p in 0 until WIDTH * HEIGHT) {
                var d = 0
                for (c in 0 until 3) d += abs((fa[p * 4 + c].toInt() and 255) - (fb[p * 4 + c].toInt() and 255))
                if (d > THRESHOLD) n++
            }
            return n
        }
        val pixels = WIDTH * HEIGHT
        val tracks = differing("snow", "shading")
        val geometry = differing("shading", "geometry")
        println("REN-63 TerrainPass GPU time: shading-only ${shadingNs / 1000} us, real depth ${geometryNs / 1000} us")
        println("REN-63 pixels changed by the tracks: $tracks; by real depth over shading-only: $geometry of $pixels")
        assertTrue(tracks > pixels / 200, "the tracks show: $tracks")
        assertTrue(geometry > pixels / 400, "real depth changes how the tracks look: $geometry")
        assertTrue(geometry < pixels / 3, "and only around them (no hole, no misplaced patch): $geometry")
        if (shadingNs > 0 && geometryNs > 0) {
            assertTrue(geometryNs - shadingNs < 200_000, "REN-44 §9: the patch costs < 0.2 ms GPU (${geometryNs - shadingNs} ns)")
        }
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        /** Sum of |r| + |g| + |b| differences. */
        const val THRESHOLD = 24
    }
}
