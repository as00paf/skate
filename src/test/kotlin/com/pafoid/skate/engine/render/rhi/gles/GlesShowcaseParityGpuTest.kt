package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.ShowcaseParityViews
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.io.File

/**
 * Full frames of every FeatureShowcase area and MainScene on GL ES against GL 3.3, then a few after a real context
 * loss on the renderer. Both backends run on the same driver, so frames must match exactly except where GL ES has no
 * equivalent format. Writes `build/and2/` and `build/and2-loss/`.
 */
@GpuTest
class GlesShowcaseParityGpuTest {
    private val showcase = ShowcaseParityViews()
    private val extraWindows = ArrayList<Long>()

    @BeforeEach
    fun setUp() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
    }

    @AfterEach
    fun tearDown() {
        extraWindows.forEach { glfwDestroyWindow(it) }
        extraWindows.clear()
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private fun gles(
        harness: BackendParityHarness, views: List<ParityView>, es30: Boolean = false, created: (GlesDevice) -> Unit = {},
    ): Map<String, ByteArray> = harness.renderAll(
        {
            GlesTestContext.loadFunctions()
            val without = if (es30) BARE_ES30 else emptySet()
            GlesDevice.create(LwjglGlesApi, withoutExtensions = without, forceEs30 = es30).also(created)
        },
        gl = false, views, contextHints = GlesTestContext::hints,
    )

    private fun tolerance(view: ParityView): FrameDiff.Tolerance = when (view.name) {
        "showcase-materials" -> CHART_CLOSE_UP
        in COMPRESSED_CHART_VIEWS -> CHART
        else -> EXACT
    }

    @Test
    fun FullFrame_EveryShowcaseAreaAndMainScene_GlesMatchesOpenGl() {
        val views = showcase.views
        val harness = BackendParityHarness(File("build/and2"), candidate = "OpenGL ES")
        showcase.settled.clear()
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val glTerrain = showcase.settled.toMap()
        showcase.settled.clear()
        val es = gles(harness, views)
        assertEquals(glTerrain, showcase.settled.toMap(), "settled terrain (GPU bytes, far tiles, resident chunks) differs between backends")
        val (report, failures) = harness.compare("GL ES full-frame parity (every pass)", views, gl, es, ::tolerance)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun FullFrame_Es30PathWithoutExtensions_EveryShowcaseAreaAndMainScene_MatchesOpenGl() {
        val views = showcase.views
        val harness = BackendParityHarness(File("build/and10"), candidate = "OpenGL ES 3.0")
        // The same lights and shadow layers as the 3.0 path keeps (GlslToGles.ES30_LIMITS): only the translation differs
        val gl = harness.renderAll({ OpenGlDevice.create(shaderLimits = GlslToGles.ES30_LIMITS) }, gl = true, views)
        val uncapped = harness.renderAll({ OpenGlDevice.create() }, gl = true, views.filter { it.name == LIGHTS_VIEW })
        var device: GlesDevice? = null
        val es = gles(harness, views, es30 = true) { device = it }
        val features = checkNotNull(device).features
        assertTrue(!features.es32 && !features.colorBufferHalfFloat && !features.depthClamp && !features.astc, "not the bare 3.0 path: $features")
        val (report, failures) = harness.compare("GL ES 3.0 path full-frame parity (every pass)", views, gl, es, ::tolerance)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        // The showcase Lights area has more lights than the 3.0 path keeps: without the limits the reference differs
        assertTrue(!uncapped.getValue(LIGHTS_VIEW).contentEquals(es.getValue(LIGHTS_VIEW)), "the light limit decides nothing in $LIGHTS_VIEW")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun ContextLoss_RendererRestoresEveryResource_AndRendersTheSameFrames() {
        val base = showcase.views.filter { it.name in LOSS_VIEWS }
        check(base.size == LOSS_VIEWS.size) { "missing views: ${LOSS_VIEWS - base.map { it.name }.toSet()}" }
        // Water and particles move with the clock: both runs render the same views in the same order, one of them with
        // a context loss after the warm-up view, so the frames compared are taken at the same times
        val warmUp = showcase.views.first { it.name == WARM_UP }.let { ParityView("warm-up", it.scene, it.passes, it.setup) }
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
        val out = File("build/and2-loss")
        val plain = gles(BackendParityHarness(out), listOf(warmUp) + base)
        val harness = BackendParityHarness(out, reference = "GL ES never lost", candidate = "GL ES restored")
        val restored = gles(harness, listOf(warmUp) + lossFirst, created = { device = it })
        val (report, failures) = harness.compare("GL ES context loss", base, plain, restored) { RESTORED }
        val lost = checkNotNull(device).targetsReadWithLostContents
        assertTrue(failures.isEmpty(), "views that changed after the context loss: $failures\n$report\ntargets read before re-rendering: $lost")
        assertTrue(lost.isEmpty(), "render targets read before anything rendered them again: $lost")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES contexts")
    }

    private companion object {
        const val WARM_UP = "showcase-lights"
        const val LIGHTS_VIEW = "showcase-lights"
        val LOSS_VIEWS = setOf("main-scene", "main-post-all", "showcase-ui-overview")

        val EXACT = FrameDiff.Tolerance(0.0, 0, 1.0)

        /** A GL ES 3.0 device with none of the extensions the backend can use: the emulator's worst case. */
        val BARE_ES30 = setOf(
            GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET,
            GlesFeatures.DEPTH_CLAMP, GlesFeatures.TIMER_QUERY, GlesFeatures.ASTC_LDR, GlesFeatures.FLOAT_LINEAR,
        )

        /** Restoring rebuilds the same resources, so at most one rounding step apart. */
        val RESTORED = FrameDiff.Tolerance(0.01, 1, 1.0)

        /**
         * Views that show the "Compressed" colour chart: desktop GL lets the driver compress it to S3TC, GL ES stores it
         * as RGBA8 (no S3TC), so its texels differ. Measured 2026-12-13: at most 0.12% of pixels (0.46% in the
         * materials close-up), mean 0.004 or less.
         */
        val COMPRESSED_CHART_VIEWS = setOf(
            "showcase-ui-overview", "showcase-joints", "showcase-vehicle", "showcase-audio",
            "showcase-prefabs", "showcase-netcode", "showcase-fog", "showcase-surfaces", "showcase-swim", "showcase-animation",
        )
        val CHART = FrameDiff.Tolerance(0.01, 0, 0.998)
        val CHART_CLOSE_UP = FrameDiff.Tolerance(0.01, 0, 0.994)
    }
}
