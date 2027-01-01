package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.NonPickable
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.text.WorldTextFacing
import com.pafoid.skate.engine.render.text.WorldTextLabel
import com.pafoid.skate.engine.render.text.WorldTextLayout
import com.pafoid.skate.engine.render.text.WorldTextList
import com.pafoid.skate.engine.render.text.testFont
import com.pafoid.skate.engine.render.ui.SdfFontData
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldTextPassTest {
    private val device = FakeRhiDevice()
    private val texts = WorldTextList()
    private val scene = Scene()
    private val latin = testFont()
    private val mono = testFont()
    private var began = true
    private val sceneFrame = mockk<SceneFrame>(relaxed = true) {
        every { began } answers { this@WorldTextPassTest.began }
        every { environment } returns null
    }
    private val camera = CameraComponent().apply {
        viewportHeight = 1000
        projection.setPerspective(Math.toRadians(90.0).toFloat(), 1f, 0.1f, 500f)
        view.setLookAt(0f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
    }
    private val cameras = mockk<CameraManager>(relaxed = true) {
        every { this@mockk.camera } returns this@WorldTextPassTest.camera
        every { transform } returns Transform()
    }
    private val shader = mockk<Shader>(relaxed = true)
    private val pass = WorldTextPass(
        shader = { shader }, pickingShader = { shader }, texts = texts,
        frameBuffer = mockk(relaxed = true) { every { sceneTarget } returns device.Target(TARGET) },
        sceneFrame = sceneFrame, cameraManager = cameras, device = { device },
    )

    private fun add(z: Float, font: SdfFontData = latin, text: String = "ab", parent: GameObject = scene): GameObject {
        val go = GameObject("text").also(parent::addChild)
        texts.add(WorldTextLabel(go, font, WorldTextLayout.layout(font, text, 0.5f, 0.5f))
            .apply { place(Matrix4f().translation(0f, 0f, z), WorldTextFacing.TRANSFORM, 1f) })
        return go
    }

    private fun events(prefix: String) = device.events.filter { it.startsWith(prefix) }

    @Test
    fun Execute_OneFont_IsOneDrawAndOneTexture() {
        add(-2f); add(-3f, text = "a"); add(-4f)
        pass.execute(scene)
        assertEquals(listOf("drawIndexed 30 from 0 x1"), events("drawIndexed"))
        assertEquals(1, device.textures.size)
        assertEquals(1, pass.draws)
    }

    @Test
    fun Execute_FontsInterleavedInDepth_KeepFarToNearInsteadOfOneDrawPerFont() {
        add(-2f, latin); add(-3f, mono, "a"); add(-4f, latin); add(-5f, latin, "a")
        pass.execute(scene)
        assertEquals(
            listOf("drawIndexed 18 from 0 x1", "drawIndexed 6 from 18 x1", "drawIndexed 12 from 24 x1"),
            events("drawIndexed"),
        )
        val bound = events("texture")
        assertEquals(bound[0], bound[2])
        assertTrue(bound[0] != bound[1])
        assertEquals(2, device.textures.size)
    }

    @Test
    fun Execute_AtlasIsOneByteWithFourMipLevelsAndCappedAnisotropy() {
        add(-2f)
        repeat(2) { pass.execute(scene) }
        val atlas = device.textures.single()
        assertEquals(PixelFormat.R8, atlas.desc.format)
        assertEquals(4, atlas.desc.mipLevels)
        assertEquals(4f, atlas.desc.sampler.anisotropy)
        assertEquals(listOf(0, 0, 100, 50), atlas.regions.single().toList())
        assertTrue(atlas.mipsGenerated)
    }

    @Test
    fun Execute_NothingVisibleOrNoFrame_BeginsNoPass() {
        pass.execute(scene)
        add(5f)
        pass.execute(scene)
        add(-2f)
        began = false
        pass.execute(scene)
        assertEquals(emptyList<String>(), device.events)
        assertEquals(0, pass.draws)
    }

    @Test
    fun Execute_SecondFrame_ReusesTheBuffers() {
        add(-2f)
        pass.execute(scene)
        val inputs = device.inputs.size
        device.events.clear()
        pass.execute(scene)
        assertEquals(inputs, device.inputs.size)
        assertEquals(emptyList<String>(), events("resize"))
    }

    @Test
    fun DrawPicking_OneRectanglePerPickableText_WithoutATexture() {
        add(-2f)
        add(-3f).isLocked = true
        add(-4f).attachComponent(NonPickable())
        val locked = GameObject("locked").also { it.isLocked = true; scene.addChild(it) }
        add(-5f, parent = locked)
        add(-6f, parent = GameObject("not in the scene"))
        add(-7f)
        pass.drawPicking(scene)
        assertEquals(listOf("drawIndexed 12 from 0 x1"), events("drawIndexed"))
        assertEquals(emptyList<String>(), events("begin") + events("texture"))
        assertEquals(PipelineStates.WORLD_TEXT_PICKING, device.pipelines.single().desc.state)
    }

    @Test
    fun Destroy_ClosesTheAtlasAndTheBuffers() {
        add(-2f)
        pass.execute(scene)
        pass.destroy()
        assertTrue(device.textures.single().closed && device.inputs.single().closed && device.pipelines.single().closed)
    }

    private companion object {
        val TARGET = RenderTargetDesc(8, 8)
    }
}
