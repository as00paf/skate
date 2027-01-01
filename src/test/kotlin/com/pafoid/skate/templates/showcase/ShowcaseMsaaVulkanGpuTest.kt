package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.renderer.passes.CloudCompositePass
import com.pafoid.skate.engine.render.renderer.passes.CloudMarchPass
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.SHOWCASE
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.ShowcaseParityViews
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.engine.render.rhi.vulkan.settleTerrain
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

@GpuTest
class ShowcaseMsaaVulkanGpuTest {
    private val showcase = ShowcaseParityViews()

    private val scenes = showcase.views.filter { it.name in SCENES } +
        ParityView(CLOUDS, SHOWCASE, { it != "DebugPass" }) { it.cloudsInTheScene() }

    private val views = scenes.flatMap { view ->
        listOf(0, SAMPLES).map { samples ->
            ParityView("${view.name}-$samples", view.scene, view.passes) { engine ->
                MsaaSettings.samples = samples
                view.setup(engine)
            }
        }
    }

    private fun Engine.cloudsInTheScene() {
        focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "clouds" }))
        val clouds = checkNotNull(sceneManager.currentScene?.getComponent<CloudLayerComponent>()) { "no clouds" }
        clouds.enabled = true
        clouds.coverage = 1f
        clouds.altitude = CLOUD_ALTITUDE
        clouds.thickness = CLOUD_THICKNESS
        showcase.settled[CLOUDS] = settleTerrain()
        renderer.renderGraph.getAllPasses().filterIsInstance<CloudMarchPass>().single().settled = true
        update(0f)
        val drawn = renderer.renderGraph.getAllPasses().filterIsInstance<CloudCompositePass>().single()
        check(drawn.drew && drawn.tier == CloudTier.VOLUMETRIC) { "clouds: ${drawn.tier}, drew ${drawn.drew}" }
    }

    @Test
    fun SceneReaders_VulkanMatchesOpenGl_WithAndWithoutMsaa() {
        assertEquals(SCENES.size + 1, scenes.size, "a view of ShowcaseParityViews was renamed")
        val errors = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/vk30"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val glSettled = showcase.settled.toMap()
        showcase.settled.clear()
        val vk = harness.renderAll(
            {
                VulkanDevice.create().also {
                    assertTrue(it.validation, "no Vulkan validation layer")
                    assertTrue(it.caps.maxSamples >= SAMPLES, "${it.caps.renderer}: ${it.caps.maxSamples} samples")
                }
            },
            gl = false, views,
        )
        assertEquals(glSettled, showcase.settled.toMap(), "the settled terrain differs between backends")
        val (report, failures) = harness.compare("VK-30 multisampled scene", views, gl, vk) {
            BackendParityHarness.TOLERANCE
        }
        assertTrue(failures.isEmpty(), "views outside tolerance: $failures\n$report")
        BackendParityHarness.assertNoValidationErrorsSince(errors)
    }

    private companion object {
        val SCENES = setOf("main-scene", "showcase-swim", "showcase-particles")
        const val CLOUDS = "showcase-clouds-in-scene"
        const val SAMPLES = 4
        const val CLOUD_ALTITUDE = 3f
        const val CLOUD_THICKNESS = 60f
    }
}
