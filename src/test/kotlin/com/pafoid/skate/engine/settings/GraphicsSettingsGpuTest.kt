package com.pafoid.skate.engine.settings

import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.engine.render.rhi.vulkan.look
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
import kotlin.math.abs

@GpuTest
class GraphicsSettingsGpuTest {
    private val out = File("build/ren162")

    @AfterEach
    fun tearDown() {
        GraphicsSettings().applyToEngine()
        PostProcessConfig.shared.quality = PostProcessQuality.DEFAULT
        RhiContext.device = null
    }

    private fun park(name: String, settings: GraphicsSettings, passes: (String) -> Boolean = { true }) =
        ParityView(name, BackendParityHarness.MAIN, passes) { engine ->
            settings.applyToEngine()
            engine.look(Vector3f(6f, 2f, 9f), Vector3f(0f, 0.5f, 0f))
        }

    private fun terrain(name: String, settings: GraphicsSettings) =
        area(name, "terrain", settings) { it in OPAQUE }

    private fun area(name: String, key: String, settings: GraphicsSettings, passes: (String) -> Boolean) =
        ParityView(name, FeatureShowcase.SCENE_NAME, passes) { engine ->
            settings.applyToEngine()
            engine.focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == key }))
        }

    @Test
    fun EverySetting_ChangesThePicture() {
        assumeTrue(glfwInit(), "no GLFW")
        val views = listOf(
            park("warm-up", BASE), park("base", BASE), park("again", BASE),
            park("msaa", BASE.copy(msaa = 4)),
            park("shadows", BASE.copy(shadowQuality = ShadowQuality.LOW)),
            park("textures", BASE.copy(textureQuality = TextureQuality.LOW)),
            park("quality", BASE.copy(quality = GraphicsQuality.LOW)),
            terrain("terrain-warm-up", BASE), terrain("terrain-base", BASE), terrain("terrain-again", BASE),
            terrain("terrain-lod", BASE.copy(lodBias = GraphicsSettings.MAX_LOD_BIAS)),
        )
        val harness = BackendParityHarness(out)
        val frames = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        frames.forEach(harness::png)

        val failures = ArrayList<String>()
        fun expect(name: String, base: String, again: String) {
            val changed = changed(frames.getValue(base), frames.getValue(name))
            val noise = changed(frames.getValue(base), frames.getValue(again))
            println("ren162 $name: $changed pixels changed, $noise without a change of settings")
            val floor = maxOf(MIN_CHANGED, noise * NOISE_FACTOR)
            if (changed < floor) failures += "$name changes $changed pixels, noise $noise"
        }
        for (name in listOf("msaa", "shadows", "textures", "quality")) expect(name, "base", "again")
        expect("terrain-lod", "terrain-base", "terrain-again")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test
    fun Msaa_SmoothsTheEdges_OnOpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        assertSmoother("gl", gl = true, { OpenGlDevice.create() })
    }

    @Test
    fun Msaa_SmoothsTheEdges_OnGles() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        try {
            assertSmoother("gles", gl = false, {
                GlesTestContext.loadFunctions()
                GlesDevice.create(LwjglGlesApi)
            }, GlesTestContext::hints)
            assertEquals(emptyList<String>(), GlesTestContext.errors.toList(), "GL errors on the GL ES context")
        } finally {
            GlesTestContext.unloadFunctions()
        }
    }

    @Test
    fun Msaa_SmoothsTheEdges_OnVulkan() {
        val errors = BackendParityHarness.assumeVulkan()
        assertSmoother("vulkan", gl = false, {
            VulkanDevice.create().also { assertTrue(it.validation, "no Vulkan validation layer") }
        })
        BackendParityHarness.assertNoValidationErrorsSince(errors)
    }

    private fun assertSmoother(tag: String, gl: Boolean, device: () -> RhiDevice, hints: (() -> Unit)? = null) {
        val views = listOf(
            park("warm-up", BASE, { it in OPAQUE }),
            park("edges-0", BASE, { it in OPAQUE }),
            park("edges-4", BASE.copy(msaa = 4), { it in OPAQUE }),
        ) + SCENE_READERS.flatMap { key ->
            listOf(0, 4).map { samples -> area("$key-$samples", key, BASE.copy(msaa = samples)) { true } }
        }
        val harness = BackendParityHarness(out)
        val frames = harness.renderAll(device, gl, views, hints)
        val (hard, smooth) = listOf("edges-0", "edges-4").map { name ->
            harness.png("$name-$tag", frames.getValue(name))
            hardSteps(frames.getValue(name))
        }
        println("ren162 $tag: $hard hard steps at 0 samples, $smooth at 4")
        assertTrue(smooth < hard * MAX_HARD_STEPS, "$hard hard steps at 0 samples, $smooth at 4")
        for (key in SCENE_READERS) {
            val (off, on) = listOf("$key-0", "$key-4").map(frames::getValue)
            harness.png("$key-0-$tag", off)
            harness.png("$key-4-$tag", on)
            val share = changed(off, on) / (off.size / 4.0)
            println("ren162 $tag $key: $share of the frame changed at 4 samples")
            assertTrue(share < MAX_READER_CHANGE, "$key: $share of the frame changed at 4 samples")
        }
    }

    private fun changed(a: ByteArray, b: ByteArray): Int =
        (0 until a.size / 4).count { p -> abs(luma(a, p) - luma(b, p)) > CHANGED }

    private fun hardSteps(rgba: ByteArray): Int =
        (1 until rgba.size / 4).count { p -> abs(luma(rgba, p) - luma(rgba, p - 1)) > HARD_STEP }

    private fun luma(rgba: ByteArray, p: Int): Int =
        (channel(rgba, p, 0) * 3 + channel(rgba, p, 1) * 6 + channel(rgba, p, 2)) / 10

    private fun channel(rgba: ByteArray, p: Int, c: Int): Int = rgba[p * 4 + c].toInt() and 0xFF

    private companion object {
        val OPAQUE = setOf("ShadowPass", "GeometryPass", "TerrainPass")
        val BASE = GraphicsSettings(
            GraphicsQuality.ULTRA, msaa = 0, shadowQuality = ShadowQuality.HIGH, textureQuality = TextureQuality.HIGH,
        )

        val SCENE_READERS = listOf("swim", "particles")
        const val MAX_READER_CHANGE = 0.1
        const val MIN_CHANGED = 500
        const val NOISE_FACTOR = 3
        const val CHANGED = 6
        const val HARD_STEP = 60
        const val MAX_HARD_STEPS = 0.8
    }
}
