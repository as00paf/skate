package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FeatureShowcaseVulkanParityGpuTest
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

/**
 * AND-2: the whole frame an exported game renders, on the GL ES 3.2 backend (desktop ES context) against OpenGL 3.3,
 * for every FeatureShowcase area and MainScene: QA-16's views and tolerances ([FeatureShowcaseVulkanParityGpuTest]).
 * Then the context-loss case on the real renderer: a few views are rendered, the context is replaced by a new one in
 * which nothing exists, the device restores, and the same views must render the same (GpuResourceCache, terrain
 * textures, render targets, the renderer's own buffers and shaders). Writes `build/and2/` and `build/and2-loss/`.
 */
@GpuTest
class GlesShowcaseParityGpuTest {
    private val reference = FeatureShowcaseVulkanParityGpuTest()
    private val extraWindows = ArrayList<Long>()

    @AfterEach
    fun tearDown() {
        extraWindows.forEach { glfwDestroyWindow(it) }
        extraWindows.clear()
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private fun gles(harness: BackendParityHarness, views: List<ParityView>, created: (GlesDevice) -> Unit = {}): Map<String, ByteArray> =
        harness.renderAll(
            { GlesTestContext.loadFunctions(); GlesDevice.create(LwjglGlesApi).also(created) },
            gl = false, views, contextHints = GlesTestContext::hints,
        )

    @Test
    fun FullFrame_EveryShowcaseAreaAndMainScene_GlesMatchesOpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        val views = reference.views
        val harness = BackendParityHarness(File("build/and2"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val es = gles(harness, views)
        val (report, failures) = harness.compare("AND-2 full-frame parity (every pass)", views, gl, es, "OpenGL ES", reference::tolerance)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
    }

    @Test
    fun ContextLoss_RendererRestoresEveryResource_AndRendersTheSameFrames() {
        assumeTrue(glfwInit(), "no GLFW")
        val base = reference.views.filter { it.name in LOSS_VIEWS }
        check(base.size == LOSS_VIEWS.size) { "missing views: ${LOSS_VIEWS - base.map { it.name }.toSet()}" }
        // Water and particles move with the clock: both runs render the same views in the same order, one of them with
        // a context loss after the warm-up view, so the frames compared are taken at the same times
        val warmUp = reference.views.first { it.name == WARM_UP }.let { ParityView("warm-up", it.scene, it.passes, it.setup) }
        var device: GlesDevice? = null
        val lossFirst = base.mapIndexed { i, view ->
            if (i > 0) view else ParityView(view.name, view.scene, view.passes) { engine ->
                val lost = checkNotNull(device)
                lost.onContextLost()
                extraWindows += GlesTestContext.createWindow()
                lost.restore()
                view.setup(engine)
            }
        }
        val plain = gles(BackendParityHarness(File("build/and2-loss")), listOf(warmUp) + base)
        val harness = BackendParityHarness(File("build/and2-loss"))
        val restored = gles(harness, listOf(warmUp) + lossFirst) { device = it }
        val (report, failures) = harness.compare("AND-2 context loss (restored vs never lost)", base, plain, restored, "OpenGL ES restored", reference::tolerance)
        val lost = checkNotNull(device).targetsReadWithLostContents
        assertTrue(failures.isEmpty(), "views that changed after the context loss: $failures\n$report\ntargets read before re-rendering: $lost")
        assertTrue(lost.isEmpty(), "render targets read before anything rendered them again: $lost")
    }

    private companion object {
        const val WARM_UP = "showcase-lights"
        val LOSS_VIEWS = setOf("main-scene", "main-post-all", "showcase-ui-overview")
    }
}
