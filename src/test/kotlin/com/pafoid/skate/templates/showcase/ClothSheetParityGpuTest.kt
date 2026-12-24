package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.gles.GlesDevice
import com.pafoid.skate.engine.render.rhi.gles.GlesTestContext
import com.pafoid.skate.engine.render.rhi.gles.LwjglGlesApi
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.VulkanDevice
import com.pafoid.skate.engine.render.rhi.vulkan.environment
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

private const val WIDTH = 1280
private const val HEIGHT = 720
private const val DT = 1f / 60f

@GpuTest
class ClothSheetParityGpuTest {
    private var shown: GameObject? = null

    private fun Engine.show(from: Float, cloth: ClothComponent?, render: RenderComponent? = null) {
        shown?.let { it.parent?.removeChild(it) }
        look(Vector3f(0.6f, 3.6f, 2f + from), Vector3f(0f, 1.4f, 2f))
        val scene = checkNotNull(sceneManager.currentScene)
        shown = cloth?.let {
            val go = GameObject("Empty").addComponent(Transform(Vector3f(0f, 2.6f, 2f))).addComponent(it)
            render?.let(go::addComponent)
            go.also(scene::addChild)
        }
    }

    private fun image(): Texture {
        val rows = ByteBuffer.allocateDirect(2 * 2 * 4)
        repeat(2) { rows.put(0).put(-1).put(0).put(-1) }
        repeat(2) { rows.put(-1).put(0).put(0).put(-1) }
        val texture = RhiContext.require().createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 2, 2))
        texture.upload(0, 0, rows.flip())
        return Texture(width = 2, height = 2, channels = 4).apply {
            rhi = texture
            texId = texture.nativeHandle.toInt()
        }
    }

    private fun view(name: String, setup: (Engine) -> Unit) =
        ParityView(name, BackendParityHarness.MAIN, { it in PASSES }, setup)

    private val views = listOf(
        view("none") { it.show(FRONT, null) },
        view("rest") { it.show(FRONT, ClothComponent()) },
        view("no-shadow") { it.show(FRONT, ClothComponent(), RenderComponent(castShadow = false)) },
        view("image") {
            it.show(FRONT, ClothComponent(), RenderComponent(material = Material(baseColorTexture = image())))
        },
        view("back") { it.show(-FRONT, ClothComponent()) },
        view("none-behind") { it.show(-FRONT, null) },
        view("wind") { engine ->
            checkNotNull(engine.environment()) { "no wind" }.windSpeed = WindField.STORM
            engine.show(FRONT, ClothComponent(simulateInEditor = true))
            repeat(90) { engine.update(DT) }
        },
    )

    @AfterEach
    fun tearDown() {
        GlesTestContext.unloadFunctions()
        RhiContext.device = null
    }

    @Test
    fun ClothSheet_OnAnEmptyObject_VulkanMatchesOpenGl() {
        val before = BackendParityHarness.assumeVulkan()
        val harness = BackendParityHarness(File("build/phy90-vulkan"), WIDTH, HEIGHT)
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, views)
        val vulkan = harness.renderAll({ VulkanDevice.create() }, gl = false, views)
        val (report, failures) = harness.compare("Cloth sheets", views, gl, vulkan) { VULKAN }
        assertTrue(failures.isEmpty(), report)
        assertDrawn(gl)
        assertDrawn(vulkan)
        BackendParityHarness.assertNoValidationErrorsSince(before)
    }

    @Test
    fun ClothSheet_OnAnEmptyObject_GlesMatchesOpenGl() {
        assumeTrue(GlesTestContext.available, "no OpenGL ES 3.2 context")
        GlesTestContext.errors.clear()
        val harness = BackendParityHarness(File("build/phy90-gles"), WIDTH, HEIGHT, candidate = "OpenGL ES")
        val gl = harness.renderAll({ OpenGlDevice.create(allowBlockCompression = false) }, gl = true, views)
        val create = {
            GlesTestContext.loadFunctions()
            GlesDevice.create(LwjglGlesApi)
        }
        val gles = harness.renderAll(create, gl = false, views, contextHints = GlesTestContext::hints)
        val (report, failures) = harness.compare("Cloth sheets", views, gl, gles) { GLES }
        assertTrue(failures.isEmpty(), report)
        assertDrawn(gles)
        assertEquals(emptyList<String>(), GlesTestContext.errors.toList())
    }

    private fun assertDrawn(frames: Map<String, ByteArray>) {
        fun changed(a: String, b: String) = 1.0 - FrameDiff(frames.getValue(a), frames.getValue(b)).within(CHANNEL)
        val shares = mapOf(
            "sheet" to changed("none", "rest"),
            "back" to changed("none-behind", "back"),
            "shadow" to changed("no-shadow", "rest"),
            "wind" to changed("rest", "wind"),
        )
        println("Cloth sheet, changed share of the frame: $shares")
        assertTrue(shares.getValue("sheet") > 0.03 && shares.getValue("back") > 0.03, "not drawn: $shares")
        assertTrue(shares.getValue("shadow") > 0.002, "no shadow: $shares")
        assertTrue(shares.getValue("wind") > 0.03, "not moved: $shares")
        val green = meanRow(frames.getValue("image"), 1)
        val red = meanRow(frames.getValue("image"), 0)
        assertTrue(green > red + 40, "the image's top row is at the top: green $green, red $red")
    }

    private fun meanRow(frame: ByteArray, channel: Int): Double {
        val rows = (0 until WIDTH * HEIGHT).filter { p ->
            val own = frame[p * 4 + channel].toInt() and 255
            val others = (0..2).filter { it != channel }.maxOf { frame[p * 4 + it].toInt() and 255 }
            own > others + 70
        }.map { it / WIDTH }
        check(rows.size > 1000) { "only ${rows.size} pixels of channel $channel" }
        return rows.average()
    }

    private companion object {
        const val FRONT = 3.2f
        const val CHANNEL = 8
        val PASSES = setOf("ShadowPass", "GeometryPass", "TransparentPass")
        val VULKAN = FrameDiff.Tolerance(maxMean = 0.25, channel = 2, minShareWithin = 0.999)
        val GLES = FrameDiff.Tolerance(maxMean = 0.01, channel = 1, minShareWithin = 0.999)
    }
}
