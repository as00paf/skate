package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class FeatureShowcaseVulkanParityGpuTest {

    private val showcase = ShowcaseParityViews()
    private val views get() = showcase.views

    internal fun tolerance(view: ParityView): FrameDiff.Tolerance = when (view.name) {
        "main-post-all" -> SSAO_TOLERANCE
        "showcase-physics" -> DEBUG_TOLERANCE
        else -> BackendParityHarness.TOLERANCE
    }

    @Test
    fun Parity_CoversEveryShowcaseArea() {
        val covered = views.map { it.name.removePrefix("showcase-") }.toSet()
        assertEquals(emptyList<String>(), FeatureShowcase.AREAS.map { it.key }.filter { it !in covered }, "showcase areas without a parity view")
    }

    @Test
    @GpuTest
    fun FullFrame_EveryShowcaseAreaAndMainScene_VulkanMatchesOpenGl() {
        val errorsBefore = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/qa16"))
        showcase.settled.clear()
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val glTerrain = showcase.settled.toMap()
        showcase.settled.clear()
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        val terrainMessage = "settled terrain (GPU bytes, far tiles, resident chunks) differs between backends"
        assertEquals(glTerrain, showcase.settled.toMap(), terrainMessage)
        val (report, failures) = harness.compare("QA-16 full-frame parity (every pass)", views, gl, vk, ::tolerance)
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        BackendParityHarness.assertNoValidationErrorsSince(errorsBefore)
    }

    private companion object {
        val SSAO_TOLERANCE = FrameDiff.Tolerance(maxMean = 0.25, channel = 16, minShareWithin = 0.99)
        val DEBUG_TOLERANCE = FrameDiff.Tolerance(maxMean = 0.25, channel = 2, minShareWithin = 0.998)
    }
}
