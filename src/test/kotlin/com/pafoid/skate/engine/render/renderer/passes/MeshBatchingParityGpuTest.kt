package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.graph.PassTimings
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.ShowcaseParityViews
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * Showcase and MainScene frames with automatic instancing and part merging against the same frames drawn one mesh part
 * at a time, on OpenGL. Writes `build/ren111/`.
 */
@GpuTest
class MeshBatchingParityGpuTest {
    private class Stats(val geometryDraws: Int, val shadowDraws: Int, val instanced: Int)

    private fun Engine.batching(on: Boolean) {
        renderer.renderResources.renderPasses.geometry.instancing.enabled = on
        renderer.renderResources.renderers.model.parts.enabled = on
    }

    private fun Engine.passDraws(name: String): Int {
        val timings = PassTimings()
        renderer.renderGraph.readTimings(timings)
        val index = renderer.renderGraph.info().passes.indexOfFirst { it.id == name }
        return if (index < 0) 0 else timings.draws[index]
    }

    /** Every view of [VIEWS]; [stats] gets each view's draws after its frames settle. */
    private fun views(on: Boolean, stats: MutableMap<String, Stats>): List<ParityView> =
        ShowcaseParityViews().views.filter { it.name in VIEWS }.map { v ->
            ParityView(v.name, v.scene, v.passes) { e ->
                e.batching(on)
                v.setup(e)
                e.update(0f)
                val instanced = EngineStats.meshesInstanced.get()
                stats[v.name] = Stats(e.passDraws("GeometryPass"), e.passDraws("ShadowPass"), instanced)
            }
        }

    @Test
    fun InstancedAndMergedDraws_MatchDrawingEachPart_WithFarFewerDrawCalls() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren111"), reference = "one draw per part", candidate = "batched")
        val off = HashMap<String, Stats>()
        val on = HashMap<String, Stats>()
        val offViews = views(on = false, off)
        val reference = harness.renderAll({ OpenGlDevice.create() }, gl = true, offViews)
        val batched = harness.renderAll({ OpenGlDevice.create() }, gl = true, views(on = true, on))

        val title = "Automatic instancing and part merging"
        val (report, failures) = harness.compare(title, offViews, reference, batched) { TOLERANCE }
        val draws = VIEWS.joinToString("\n") { v ->
            val a = off.getValue(v); val b = on.getValue(v)
            "%-24s geometry %4d -> %4d, shadow %4d -> %4d, instanced meshes %d".format(
                v, a.geometryDraws, b.geometryDraws, a.shadowDraws, b.shadowDraws, b.instanced,
            )
        }
        println(draws)
        File("build/ren111/draws.txt").writeText(draws)
        assertTrue(failures.isEmpty(), "views that differ with batching: $failures\n$report")
        val overview = "showcase-ui-overview"
        assertTrue(on.getValue(overview).instanced > 0, "nothing was instanced in $overview\n$draws")
        val halved = on.getValue(overview).geometryDraws * 2 < off.getValue(overview).geometryDraws
        assertTrue(halved, "draw calls did not halve in $overview\n$draws")
    }

    private companion object {
        val VIEWS = listOf(
            "main-scene", "main-skater", "showcase-ui-overview",
            "showcase-lights", "showcase-animation", "showcase-materials",
        )

        /** Same driver, same depth results: batching must not change a pixel. */
        val TOLERANCE = FrameDiff.Tolerance(0.0, 0, 1.0)
    }
}
