package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer

/**
 * Sun shadows read their cascade matrices from the `ShadowBlock` uniform buffer: with the shadow pass on, the
 * showcase's shadow area must darken a bounded part of the frame and nothing else, on GL, GL ES 3.2 and the bare GL ES
 * 3.0 path. Matrices that never reached the block would shadow everything or nothing. Writes `build/ren98/`.
 */
@GpuTest
class ShadowMatrixBlockGpuTest {
    private val out = File("build/ren98").apply { mkdirs() }

    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    private val sun: (Engine) -> Unit = { e ->
        val target = FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "shadows" })
        e.cameraManager.transform.translation.set(target.position)
        e.cameraManager.transform.rotation.set(target.rotation)
    }

    private val views = listOf(
        ParityView("sun-on", SHOWCASE, { it == "GeometryPass" || it == "ShadowPass" }, sun),
        ParityView("sun-off", SHOWCASE, { it == "GeometryPass" }, sun),
    )

    @Test
    fun ShadowPassOn_DarkensABoundedRegion_OnGlAndGles() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        val harness = BackendParityHarness(out)
        val backends = linkedMapOf(
            "gl" to harness.renderAll({ OpenGlDevice.create() }, gl = true, views),
            "gles32" to gles(harness, es30 = false),
            "gles30" to gles(harness, es30 = true),
        )

        val report = StringBuilder("Cascade matrices from ShadowBlock, shadow pass on vs off\n")
        val failures = ArrayList<String>()
        for ((backend, frames) in backends) {
            val on = frames.getValue("sun-on")
            val off = frames.getValue("sun-off")
            png("$backend-sun-on", on)
            png("$backend-sun-off", off)
            val (changed, darker) = shadowShare(on, off)
            val ok = changed in MIN_SHADOWED..MAX_SHADOWED && darker >= MIN_DARKER
            report.append("%-7s changed %.4f of the frame, %.3f of them darker%s\n"
                .format(backend, changed, darker, if (ok) "" else "  <-- FAIL"))
            if (!ok) failures += backend
        }
        println(report)
        File(out, "report.txt").writeText(report.toString())
        assertTrue(failures.isEmpty(), "shadows missing or everywhere: $failures\n$report")
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
    }

    private fun gles(harness: BackendParityHarness, es30: Boolean) = harness.renderAll(
        {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi, withoutExtensions = if (es30) BARE_ES30 else emptySet(), forceEs30 = es30)
        },
        gl = false, views, contextHints = GlesTestContext::hints,
    )

    /** Share of pixels that changed by more than a rounding step, and the share of those that got darker. */
    private fun shadowShare(on: ByteArray, off: ByteArray): Pair<Double, Double> {
        var changed = 0
        var darker = 0
        for (p in 0 until on.size / 4) {
            val a = luma(on, p)
            val b = luma(off, p)
            if (kotlin.math.abs(a - b) > 6) {
                changed++
                if (a < b) darker++
            }
        }
        return changed.toDouble() / (on.size / 4) to if (changed == 0) 0.0 else darker.toDouble() / changed
    }

    private fun luma(rgba: ByteArray, p: Int): Int =
        ((rgba[p * 4].toInt() and 0xFF) * 3 + (rgba[p * 4 + 1].toInt() and 0xFF) * 6 + (rgba[p * 4 + 2].toInt() and 0xFF)) / 10

    private fun png(name: String, rgba: ByteArray) {
        val flipped = ByteBuffer.allocateDirect(rgba.size)
        for (row in 0 until HEIGHT) flipped.put((HEIGHT - 1 - row) * WIDTH * 4, rgba, row * WIDTH * 4, WIDTH * 4)
        stbi_write_png(File(out, "$name.png").absolutePath, WIDTH, HEIGHT, 4, flipped, WIDTH * 4)
    }

    private companion object {
        const val SHOWCASE = FeatureShowcase.SCENE_NAME
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val MIN_SHADOWED = 0.005
        const val MAX_SHADOWED = 0.6
        const val MIN_DARKER = 0.9

        val BARE_ES30 = setOf(
            GlesFeatures.COLOR_BUFFER_FLOAT, GlesFeatures.COLOR_BUFFER_HALF_FLOAT, GlesFeatures.PACKED_FLOAT_TARGET,
            GlesFeatures.DEPTH_CLAMP, GlesFeatures.TIMER_QUERY, GlesFeatures.ASTC_LDR, GlesFeatures.FLOAT_LINEAR,
        )
    }
}
