package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.terrain.TerrainDebug
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/** The driving state is compared before the pixels, so a state mismatch fails as such and not as a pixel diff. */
@GpuTest
class VulkanSurfaceTrailParityGpuTest {
    private val colour = { pass: String -> pass == "GeometryPass" || pass == "TerrainPass" }

    private val states = ArrayList<List<Long>>()

    /** The engine stat counts one frame only. */
    private var uploaded = 0L

    @AfterEach
    fun tearDown() { TerrainDebug.trailGeometry = true }

    private fun Engine.hills() = checkNotNull(sceneManager.currentScene?.findFirstByName(FeatureShowcase.TERRAIN)) { "no Hills" }

    private fun Engine.hillsPosition(): Vector3f = hills().getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())

    /** Settles on the identity of the resident chunk set, not on stable counts. */
    private fun Engine.settle() {
        val t = hills().getComponent<TerrainComponent>()!!
        var stable = 0
        var last: Any? = null
        var frames = 0
        while (stable < SETTLE_FRAMES && frames < MAX_SETTLE_FRAMES) {
            update(0f)
            uploaded += EngineStats.trailTexelsUploaded.get()
            Thread.sleep(2)
            frames++
            val now = listOf(EngineStats.terrainGpuBytes.get(), t.runtime.trails.tileCount, t.runtime.version) +
                t.runtime.chunks.map { it.cz * 4096 + it.cx }.toSet()
            stable = if (now == last && EngineStats.terrainQueued.get() == 0) stable + 1 else 0
            last = now
        }
        check(stable >= SETTLE_FRAMES) { "terrain did not settle in $MAX_SETTLE_FRAMES frames" }
    }

    private fun Engine.closeUp(fromFar: Boolean = false) {
        val p = hillsPosition()
        val field = checkNotNull(hills().getComponent<TerrainComponent>()!!.runtime.heightField) { "the Hills never built" }
        if (!fromFar) {
            val ground = field.heightAt(0f, -6f) + p.y
            look(Vector3f(p.x + 0.7f, ground + 1.4f, p.z - 6f), Vector3f(p.x, ground - 0.4f, p.z + 4f))
        } else {
            val ground = field.heightAt(0f, 7f) + p.y
            look(Vector3f(p.x - 0.8f, ground + 1.6f, p.z + 7f), Vector3f(p.x + 0.3f, ground - 0.4f, p.z - 3f))
        }
    }

    private fun Engine.record() {
        val t = hills().getComponent<TerrainComponent>()!!
        states += listOf(t.runtime.trails.tileCount.toLong(), uploaded, EngineStats.terrainTriangles.get().toLong())
        uploaded = 0
    }

    private val views = listOf(
        ParityView("trails-shading", SHOWCASE, colour) { e ->
            val hills = e.hills().getComponent<TerrainComponent>()!!
            var frames = 0
            while (hills.runtime.heightField == null && frames++ < 600) e.update(1f / 60f)
            // Let the debounced rebuild finish before stamping
            hills.layers.replaceAll { it.copy(surface = "snow") }
            repeat(60) { e.update(1f / 60f) }
            e.settle()
            val p = e.hillsPosition()
            val queries = SurfaceQueries().apply { addTerrain(hills.runtime, hills.effectiveLayers(), p.x, p.y, p.z) }
            for (dx in listOf(-0.25f, 0.25f)) queries.stamp(p.x + dx, p.z - 8f, p.x + dx, p.z + 8f, 0.1f, 1f, TrailStampKind.WHEEL)
            var z = -6f
            while (z < 8f) { queries.stamp(p.x + 1.2f, p.z + z, 0.14f, 1f, TrailStampKind.FOOT); z += 0.7f }
            TerrainDebug.trailGeometry = false
            e.closeUp()
            e.settle()
        },
        ParityView("trails-geometry", SHOWCASE, colour) { e ->
            e.record()
            TerrainDebug.trailGeometry = true
            e.closeUp()
            e.settle()
        },
        ParityView("trails-scrolled", SHOWCASE, colour) { e ->
            e.record()
            val p = e.hillsPosition()
            // Leave far enough that the ruts scroll out of the 102.4 m field's centre and the patch goes inactive
            e.look(Vector3f(p.x, p.y + 30f, p.z + 70f), Vector3f(p.x, p.y, p.z + 90f))
            e.settle()
            e.closeUp(fromFar = true)
            e.settle()
        },
    )

    @Test
    fun SurfaceTrails_EveryView_VulkanMatchesOpenGl() {
        assumeTrue(RhiBackend.selected() == RhiBackend.VULKAN, "Vulkan is opt-in: set SKATE_RHI=vulkan")
        assumeTrue(glfwInit(), "no GLFW")
        assumeTrue(runCatching { VulkanDevice.create().close() }.isSuccess, "no Vulkan driver")
        val errorsBefore = VulkanDevice.validationErrors
        val harness = BackendParityHarness(File("build/vk13"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views + last).also { TerrainDebug.trailGeometry = true }
        uploaded = 0
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views + last).also { TerrainDebug.trailGeometry = true }
        println("VK-13 (trail tiles, field texels uploaded, terrain triangles) per view, gl then vulkan: $states")
        assertEquals(views.size * 2, states.size, "every view recorded its state")
        val (glStates, vkStates) = states.chunked(views.size).let { it[0] to it[1] }
        assertEquals(glStates, vkStates, "the trail state the frames were drawn with is the same on both backends")
        assertTrue(glStates.all { it[0] > 0 }, "the stamps made trail tiles: $glStates")
        assertTrue(glStates[0][1] > 0 && glStates[2][1] > 0, "the stamps and the scroll uploaded texels into the field: $glStates")
        assertTrue(glStates[1][2] > glStates[0][2], "real depth adds the trail patch's triangles: $glStates")
        val (report, failures) = harness.compare("VK-13 surface trails parity", views, gl, vk) { VulkanGeometryParityGpuTest.TOLERANCE }
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(VulkanDevice.validationErrors == errorsBefore, "Vulkan validation errors (see the skate.rhi.vulkan log)")
    }

    private val last = ParityView("record", SHOWCASE, colour) { e -> e.record() }

    private companion object {
        const val SETTLE_FRAMES = 30
        const val MAX_SETTLE_FRAMES = 1500
    }
}
