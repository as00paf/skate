package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.marks.HoleTexture
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.ShowcaseParityViews
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.io.File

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

    private fun uncompressedOpenGl(shaderLimits: Map<String, Int> = emptyMap()): OpenGlDevice =
        OpenGlDevice.create(shaderLimits = shaderLimits, allowBlockCompression = false)

    @Test
    fun FullFrame_EveryShowcaseAreaAndMainScene_GlesMatchesOpenGl() {
        val views = showcase.views
        val harness = BackendParityHarness(File("build/and2"), candidate = "OpenGL ES")
        showcase.settled.clear()
        val gl = harness.renderAll({ uncompressedOpenGl() }, gl = true, views)
        val glTerrain = showcase.settled.toMap()
        showcase.settled.clear()
        var device: GlesDevice? = null
        val es = gles(harness, views) { device = it }
        val depthClamp = checkNotNull(device).features.depthClamp
        assertEquals(glTerrain, showcase.settled.toMap(), "settled terrain (GPU bytes, far tiles, resident chunks) differs between backends")
        val title = "GL ES full-frame parity (every pass)"
        val (report, failures) = harness.compare(title, views, gl, es) { if (depthClamp) EXACT else shaderDepth(it) }
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun FullFrame_Es30PathWithoutExtensions_ViewsThatUseWhatDiffers_MatchOpenGl() {
        val views = showcase.views.filter { it.name in ES30_VIEWS }
        assertEquals(ES30_VIEWS, views.map { it.name }.toSet(), "missing views")
        val harness = BackendParityHarness(File("build/and10"), candidate = "OpenGL ES 3.0")
        val gl = harness.renderAll({ uncompressedOpenGl(GlslToGles.ES30_LIMITS) }, gl = true, views)
        val uncapped = harness.renderAll({ uncompressedOpenGl() }, gl = true, views.filter { it.name == LIGHTS_VIEW })
        var device: GlesDevice? = null
        val es = gles(harness, views, es30 = true) { device = it }
        val features = checkNotNull(device).features
        assertTrue(!features.es32 && !features.colorBufferHalfFloat && !features.depthClamp && !features.astc, "not the bare 3.0 path: $features")
        val title = "GL ES 3.0 path full-frame parity (every pass)"
        val (report, failures) = harness.compare(title, views, gl, es, ::shaderDepth)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        assertTrue(!uncapped.getValue(LIGHTS_VIEW).contentEquals(es.getValue(LIGHTS_VIEW)), "the light limit decides nothing in $LIGHTS_VIEW")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun SurfaceMarks_OnBothGlesPaths_MatchOpenGl() {
        val views = listOf(MARKS_BARE, MARKS_LAID, MARKS_HOLES).map { name ->
            ParityView(name, BackendParityHarness.MAIN, { it in MARKS_PASSES }) { engine ->
                engine.look(Vector3f(0f, 7f, 8f), Vector3f(0f, 1f, 0f))
                val marks = checkNotNull(engine.sceneManager.currentScene).surfaceMarks
                val strip = marks.strip(0.8f)
                if (name == MARKS_LAID) {
                    for (i in 0..20) strip.add(Vector3f(-4f + 0.4f * i, 3f, 0.02f * i * i), Vector3f(0f, 1f, 0f), 0.6f)
                }
                if (name == MARKS_HOLES) {
                    for (i in 0 until 12) {
                        val point = Vector3f(-4f + 0.7f * i, 3f, 0.3f * (i % 3))
                        marks.hole(point, Vector3f(0f, 1f, 0f), 0.8f, HoleTexture.entries[i % HoleTexture.entries.size])
                    }
                }
            }
        }
        for (es30 in listOf(false, true)) {
            val candidate = if (es30) "GL ES 3.0" else "GL ES"
            val harness = BackendParityHarness(File("build/ren146-gles"), candidate = candidate)
            val limits = if (es30) GlslToGles.ES30_LIMITS else emptyMap()
            GlesTestContext.unloadFunctions()
            val gl = harness.renderAll({ uncompressedOpenGl(limits) }, gl = true, views)
            val es = gles(harness, views, es30 = es30)
            val (report, failures) = harness.compare("Surface marks", views, gl, es) { EXACT }
            assertTrue(failures.isEmpty(), report)
            for (laid in listOf(MARKS_LAID, MARKS_HOLES)) {
                val marked = 1.0 - FrameDiff(es.getValue(MARKS_BARE), es.getValue(laid)).within(5)
                assertTrue(marked > MIN_MARKED, "$laid changes $marked of the frame")
            }
        }
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    @Test
    fun ContextLoss_RendererRestoresEveryResource_AndRendersTheSameFrames() {
        val base = showcase.views.filter { it.name in LOSS_VIEWS }
        check(base.size == LOSS_VIEWS.size) { "missing views: ${LOSS_VIEWS - base.map { it.name }.toSet()}" }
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
        const val MAIN_SCENE = "main-scene"
        const val MIN_MARKED = 0.01
        const val MARKS_BARE = "marks-none"
        const val MARKS_LAID = "marks-laid"
        const val MARKS_HOLES = "marks-holes"
        val MARKS_PASSES = setOf("GeometryPass", "TransparentPass", "SurfaceMarksPass")
        val ES30_VIEWS = setOf(
            MAIN_SCENE, LIGHTS_VIEW, "showcase-shadows", "showcase-materials", "showcase-ui-overview",
        )
        val LOSS_VIEWS = setOf(MAIN_SCENE, "main-post-all", "showcase-ui-overview")

        val EXACT = FrameDiff.Tolerance(0.0, 0, 1.0)

        val SHADER_DEPTH = FrameDiff.Tolerance(0.0001, 1, 1.0)

        val SHADER_DEPTH_MAIN_SCENE = FrameDiff.Tolerance(0.00001, 2, 1.0)

        fun shaderDepth(view: ParityView) = if (view.name == MAIN_SCENE) SHADER_DEPTH_MAIN_SCENE else SHADER_DEPTH

        val BARE_ES30 = setOf(
            GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET,
            GlesFeatures.DEPTH_CLAMP, GlesFeatures.TIMER_QUERY, GlesFeatures.ASTC_LDR, GlesFeatures.FLOAT_LINEAR,
        )

        val RESTORED = FrameDiff.Tolerance(0.01, 1, 1.0)
    }
}
