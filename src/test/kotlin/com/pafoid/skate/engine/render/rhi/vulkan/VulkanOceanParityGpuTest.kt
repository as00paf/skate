package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * The ocean views of OceanGpuTest on both backends: the island alone, the island with its sea (the R8 shore mask
 * sampled in both stages, an inland basin left dry), and two views 3 m under the sea (fog mode 4, Snell's window). The
 * last view adds a turned pool that cuts the ocean, so the uOceanCutA/B arrays are live.
 *
 * Driving state, asserted equal before the pixels: the shore mask's texels, its sea test at the basin and offshore, and
 * the ocean's draws per view.
 */
@GpuTest
class VulkanOceanParityGpuTest {
    private val passes = { pass: String -> pass == "GeometryPass" || pass == "TerrainPass" || pass == "WaterPass" }
    private val at = Vector3f(1000f, 0f, 0f)
    private val eye = Vector3f(1000f, 120f, 0.01f)
    private var ocean: OceanComponent? = null

    /** Per backend: mask hash, sea at the basin and offshore, then the ocean's draws per view. */
    private val states = ArrayList<List<Any>>()
    private val state = ArrayList<Any>()

    private fun Engine.draws() = renderer.renderResources.renderPasses.water.ocean.drawsIssued

    private fun Engine.addIsland() {
        val scene = sceneManager.currentScene!!
        val terrain = TerrainComponent(
            sizeMetres = 128f, chunkQuads = 32, heightScaleMetres = 30f, recipe = TerrainPreset.ISLAND.recipe(),
            streaming = TerrainStreaming.OFF,
            stamps = mutableListOf(TerrainStamp(width = 20f, depth = 20f, y = -6f, mode = StampMode.LOWER_TO, falloff = 2f)),
        )
        scene.addChild(GameObject("Island").addComponent(Transform(Vector3f(at))).addComponent(terrain))
        update(1f / 60f)
    }

    private fun Engine.addOcean() {
        val scene = sceneManager.currentScene!!
        val o = OceanComponent(seaLevel = 0f).also { ocean = it }
        scene.addChild(GameObject("Ocean").addComponent(o))
        for (features in listOf(setOf(ShaderFeature.OCEAN), setOf(ShaderFeature.OCEAN, ShaderFeature.PICKING))) {
            assertNotNull(assetsManager.getShaderVariant(EngineDefaults.Shaders.WATER, features).rhi, "$features")
        }
        o.runtime.refresh(o, OceanRuntime.findTerrain(scene), null)
        val mask = checkNotNull(o.runtime.awaitMask()) { "a mask over the terrain" }
        state += mask.texels(4f).contentHashCode()
        state.add(listOf(mask.isSea(at.x, at.z), mask.isSea(at.x + 70f, at.z)))
        // The OCEAN + PICKING variant draws on this backend too
        renderer.renderResources.renderPasses.picking.renderNow(scene)
    }

    private val views = listOf(
        ParityView("island-dry", MAIN, passes) { it.addIsland(); it.look(eye, at) },
        ParityView("island-sea", MAIN, passes) { it.addOcean(); it.look(eye, at) },
        ParityView("under-ahead", MAIN, passes) { state += it.draws(); it.look(Vector3f(1150f, -3f, 0f), Vector3f(1250f, -3f, 0f)) },
        ParityView("under-up", MAIN, passes) { state += it.draws(); it.look(Vector3f(1150f, -3f, 0f), Vector3f(1150f, 10f, 0.01f)) },
        ParityView("pool-cut", MAIN, passes) { e ->
            state += e.draws()
            // A turned pool on the open sea, its surface 1 m below sea level: it shows only where the ocean is cut out
            val pool = WaterComponent(sizeX = 24f, sizeZ = 12f, depth = 3f, cutsOcean = true)
            e.sceneManager.currentScene!!.addChild(GameObject("Pool").addComponent(Transform(Vector3f(1072f, -1f, 25f), rotation = Vector3f(0f, 30f, 0f))).addComponent(pool))
            e.update(1f / 60f)
            e.look(eye, at)
        },
    )

    private val last = ParityView("record", MAIN, passes) { e ->
        state += e.draws()
        states += ArrayList(state)
        state.clear()
        ocean = null
    }

    @Test
    fun Ocean_EveryView_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(File("build/vk17"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views + last)
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views + last)

        println("VK-17 (mask hash, [basin sea, open sea], draws island-sea, under-ahead, under-up, pool-cut), gl then vulkan: $states")
        assertEquals(2, states.size, "both backends recorded their state")
        assertEquals(states[0], states[1], "the same mask and ocean draws on both backends")
        assertEquals(listOf(false, true), states[0][1], "basin dry, open sea wet")
        for (d in states[0].drop(2)) assertTrue(d as Int in 1..33, "ocean draws per view: ${states[0]}")

        val cut = FrameDiff(gl.getValue("island-sea"), gl.getValue("pool-cut")).perPixel.count { it > 6 }
        println("VK-17 the pool changes %d pixels of the island-sea view".format(cut))
        assertTrue(cut > 1280 * 720 / 200, "the pool and its ocean cut draw: $cut")

        // Ahead, 3 m under the sea, the whole view is the water's fog: one colour by design, which the harness's
        // flat-frame guard would refuse. Same tolerance, and the frame must be the blue fog, not a clear colour.
        val fogged = views.single { it.name == "under-ahead" }
        val fog = FrameDiff(gl.getValue(fogged.name), vk.getValue(fogged.name))
        val ahead = vk.getValue(fogged.name)
        val blue = (0 until 1280 * 720).count { p -> (ahead[p * 4 + 2].toInt() and 255) > (ahead[p * 4].toInt() and 255) }
        println("VK-17 under-ahead: ${fog.summary()}, ${"%.3f".format(blue / (1280.0 * 720))} of the Vulkan view is blue")
        assertTrue(fog.meets(VulkanGeometryParityGpuTest.TOLERANCE), "under-ahead outside tolerance: ${fog.summary()}")
        assertTrue(blue > 1280 * 720 * 0.9, "under water the Vulkan view is the water's colour: $blue")
        harness.png("under-ahead-gl", gl.getValue(fogged.name)); harness.png("under-ahead-vulkan", ahead)

        val (report, failures) = harness.compare("VK-17 ocean parity", views - fogged, gl, vk) { VulkanGeometryParityGpuTest.TOLERANCE }
        File("build/vk17/report.txt").appendText("under-ahead (one fog colour by design) ${fog.summary()}, ${"%.3f".format(blue / (1280.0 * 720))} blue\n")
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }
}
