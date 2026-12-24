package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CloudCompositePassTest {
    private val cmd = mockk<RhiCommandList>(relaxed = true)
    private val device = mockk<RhiDevice>(relaxed = true).also { every { it.commandList() } returns cmd }
    private val weather = mockk<RhiTexture>(relaxed = true)
    private val detail = mockk<RhiTexture>(relaxed = true)
    private var ready = true
    private val textures = mockk<CloudTextures>(relaxed = true).also {
        every { it.request(any()) } answers { ready }
        every { it.weather } answers { if (ready) weather else null }
        every { it.detail } answers { if (ready) detail else null }
        every { it.fade() } returns 1f
    }
    private val shader = mockk<Shader>(relaxed = true)
    private val camera = CameraComponent().apply {
        projection.setPerspective(Math.toRadians(60.0).toFloat(), 16f / 9f, 0.1f, 500f)
        view.setLookAt(0f, 2f, 0f, 0f, 5f, -20f, 0f, 1f, 0f)
    }
    private val cameras = mockk<CameraManager>(relaxed = true) {
        every { this@mockk.camera } returns this@CloudCompositePassTest.camera
        every { transform } returns Transform().apply { worldMatrix.set(Matrix4f().translation(0f, 2f, 0f)) }
    }

    private fun pass(program: Shader? = shader) = CloudCompositePass(
        shader = { program },
        view = CloudView(mockk(relaxed = true), cameras),
        textures = textures,
        device = { device },
    ).apply { graphics = { PostProcessQuality.HIGH } }

    private fun sceneWith(clouds: CloudLayerComponent?) = Scene().also { s -> clouds?.let { s.addComponent(it) } }

    @Test
    fun Declares_ReadModifyWriteOfTheSceneColour_WithAnOptionalCloudLayer() {
        val p = pass()
        assertEquals("CloudCompositePass", p.name)
        assertTrue(RenderResourceIds.SCENE_COLOR in p.inputs && RenderResourceIds.SCENE_COLOR in p.outputs)
        assertTrue(RenderResourceIds.SCENE_DEPTH in p.inputs)
        assertEquals(setOf(RenderResourceIds.CLOUD_LAYER), p.optionalInputs)
        assertTrue(RenderResourceIds.CLOUD_LAYER in RenderResourceIds.ALL)
    }

    @Test
    fun NoComponent_DrawsNothing_AndTouchesNoTexture() {
        val p = pass()
        p.execute(sceneWith(null))
        assertEquals(CloudTier.OFF, p.tier)
        assertFalse(p.drew)
        verify(exactly = 0) { textures.request(any()) }
        verify(exactly = 0) { cmd.beginPass(any(), any(), any(), any()) }
    }

    @Test
    fun DisabledOrOff_DrawsNothing() {
        val p = pass()
        p.execute(sceneWith(CloudLayerComponent().apply { enabled = false }))
        assertEquals(CloudTier.OFF, p.tier)
        p.execute(sceneWith(CloudLayerComponent(quality = CloudQuality.OFF)))
        assertEquals(CloudTier.OFF, p.tier)
        verify(exactly = 0) { cmd.beginPass(any(), any(), any(), any()) }
    }

    @Test
    fun TexturesStillGenerating_DrawsNothingYet() {
        ready = false
        val p = pass()
        p.execute(sceneWith(CloudLayerComponent(seed = 9)))
        assertEquals(CloudTier.FLAT, p.tier, "flat without a march pass")
        assertFalse(p.drew)
        verify { textures.request(9) }
        verify(exactly = 0) { cmd.beginPass(any(), any(), any(), any()) }
    }

    @Test
    fun Ready_DrawsOneQuadOverTheSceneTarget_WithBothTextures() {
        val p = pass()
        p.execute(sceneWith(CloudLayerComponent()))
        assertTrue(p.drew)
        verifyOrder {
            cmd.beginPass(any(), any(), any(), any())
            cmd.setTexture(0, weather)
            cmd.setTexture(1, detail)
            cmd.setPipeline(any())
            cmd.draw(6, any(), any())
            cmd.endPass()
        }
    }

    @Test
    fun NoShader_DrawsNothing() {
        val p = pass(program = null)
        p.execute(sceneWith(CloudLayerComponent()))
        assertFalse(p.drew)
        verify(exactly = 0) { cmd.draw(any(), any(), any()) }
    }
}
