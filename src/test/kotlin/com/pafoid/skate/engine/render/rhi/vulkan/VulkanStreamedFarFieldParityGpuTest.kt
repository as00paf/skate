package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * VK-11 (REN-37 task 12): a streamed terrain with its far field renders on Vulkan as on OpenGL. A 4 km streamed island
 * behind MainScene: detail chunks stream in through the budgeted upload queue (dynamic chunk streams, splat atlas
 * layers), the far field draws overview tiles shaded from the macro colour map (`uFarTile`, `uMacro` on unit 10,
 * `uMacroArea`). The camera then moves 600 m, so chunks are evicted and re-streamed into reused slots and atlas
 * layers and far tiles rebuild; the last view clears the macro (`uFarTile` 2, no texture bound). The picking pass
 * runs the far field's PICKING draw. Opt-in (`SKATE_RHI=vulkan`), GPU-only (@GpuTest). Writes
 * `build/vk11/<view>-{gl,vulkan,diff}.png` and `build/vk11/report.txt`.
 */
@GpuTest
class VulkanStreamedFarFieldParityGpuTest {
    private val colour = { pass: String -> pass == "GeometryPass" || pass == "TerrainPass" }
    private val shadowed = { pass: String -> pass == "GeometryPass" || pass == "ShadowPass" || pass == "TerrainPass" }

    /** Resident chunks and far tiles drawn once each view settled, per backend (gl views first, then vulkan). */
    private val counts = ArrayList<Pair<Int, Int>>()
    private var terrain: TerrainComponent? = null

    private fun Engine.addStreamedIsland() {
        random.reseed(SEED)
        val t = TerrainComponent(sizeMetres = 4096f, sampleSpacing = 2f, chunkQuads = 64, heightScaleMetres = 120f,
            recipe = TerrainPreset.ISLAND.recipe(), streaming = TerrainStreaming.ON)
        terrain = t
        sceneManager.currentScene!!.addChild(GameObject("[VK-11] Big Island").addComponent(Transform().apply { translation.set(0f, -8f, -2100f) })
            .addComponent(t))
        look(NEAR_EYE, NEAR_TARGET)
        update(1f / 60f)
        t.runtime.awaitOverview()
    }

    /**
     * Renders until streaming settles: the macro is baked, nothing is queued, and the resident chunk set, the uploaded
     * bytes and the far tiles drawn hold for [STABLE] frames (load completion and the time-budgeted upload queue run at
     * a backend- and machine-dependent pace).
     */
    private fun Engine.settle() {
        val runtime = terrain!!.runtime
        var stable = 0
        var last: Any? = null
        var frames = 0
        while (stable < STABLE && frames < MAX_SETTLE_FRAMES) {
            update(1f / 60f)
            Thread.sleep(2)
            frames++
            val now = Triple(EngineStats.terrainGpuBytes.get(), EngineStats.terrainFarTiles.get(), runtime.chunks.map { it.cz * 4096 + it.cx }.toSet())
            stable = if (now == last && EngineStats.terrainQueued.get() == 0 && runtime.macro != null) stable + 1 else 0
            last = now
        }
        check(stable >= STABLE) { "streaming did not settle in $MAX_SETTLE_FRAMES frames" }
        renderer.renderResources.renderPasses.picking.renderNow(sceneManager.currentScene!!) // far field PICKING draw
    }

    private fun record() {
        counts += EngineStats.terrainResidentChunks.get() to EngineStats.terrainFarTiles.get()
    }

    private val views = listOf(
        ParityView("streamed", MAIN, colour) { e -> e.addStreamedIsland(); e.settle(); e.look(NEAR_EYE, NEAR_TARGET) },
        ParityView("streamed-horizon", MAIN, colour) { e -> record(); e.look(Vector3f(0f, 400f, 200f), Vector3f(0f, 0f, -3000f)); e.settle() },
        // The shadow pass runs the streamed chunks' DEPTH_ONLY casters (its cascades do not reach the island's slopes here)
        ParityView("streamed-moved", MAIN, shadowed) { e ->
            e.look(MOVED_EYE, MOVED_TARGET); e.settle(); e.look(MOVED_EYE, MOVED_TARGET) },
        ParityView("streamed-no-macro", MAIN, colour) { e -> record(); terrain!!.runtime.macro = null; e.look(MOVED_EYE, MOVED_TARGET) },
    )

    @Test
    fun StreamedFarField_EveryView_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(File("build/vk11"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        val (report, failures) = harness.compare("VK-11 streamed terrain and far field parity", views, gl, vk) { VulkanGeometryParityGpuTest.TOLERANCE }
        println("VK-11 (resident chunks, far tiles) gl near, gl moved, vulkan near, vulkan moved: $counts")
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(counts.size == 4 && counts.all { it.first > 0 && it.second > 0 }, "detail chunks and far tiles drew: $counts")
        assertTrue(counts[0] == counts[2] && counts[1] == counts[3], "same chunks and tiles on both backends: $counts")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

    private companion object {
        const val SEED = 0x5EA7E_11L
        const val STABLE = 60
        const val MAX_SETTLE_FRAMES = 2000
        val NEAR_EYE = Vector3f(0f, 40f, 60f)
        val NEAR_TARGET = Vector3f(0f, 10f, -200f)
        val MOVED_EYE = Vector3f(500f, 60f, -400f)
        val MOVED_TARGET = Vector3f(300f, 10f, -900f)
    }
}
