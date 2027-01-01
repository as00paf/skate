package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.marks.MarkKind
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.state.PipelineStates
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SurfaceMarksPassTest {
    private val device = FakeRhiDevice()
    private var began = true
    private val sceneFrame = mockk<SceneFrame>(relaxed = true) {
        every { began } answers { this@SurfaceMarksPassTest.began }
        every { environment } returns null
    }
    private val cameras = mockk<CameraManager>(relaxed = true) {
        every { camera } returns CameraComponent()
        every { transform } returns Transform()
    }
    private val shader = mockk<Shader>(relaxed = true)
    private val holeShader = mockk<Shader>(relaxed = true)
    private var holeTexture: RhiTexture? = device.Texture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 4, 4))
    private val pass = SurfaceMarksPass(
        skidShader = { shader }, holeShader = { holeShader }, holeTexture = { holeTexture },
        frameBuffer = mockk(relaxed = true) { every { sceneTarget } returns device.Target(RenderTargetDesc(8, 8)) },
        sceneFrame = sceneFrame, cameraManager = cameras, device = { device },
    )

    private fun marked(segments: Int) = Scene().also { lay(it, 0, segments) }

    private fun lay(scene: Scene, from: Int, to: Int) {
        val strip = scene.surfaceMarks.strip(0.2f)
        for (i in from..to) strip.add(Vector3f(0f, 0f, -i.toFloat()), Vector3f(0f, 1f, 0f), 0.5f)
    }

    private fun events(prefix: String) = device.events.filter { it.startsWith(prefix) }

    @Test
    fun Execute_EveryStrip_IsOneDraw() {
        val scene = marked(3)
        lay(scene, 10, 12)
        pass.execute(scene)
        assertEquals(listOf("drawIndexed 30 from 0 x1"), events("drawIndexed"))
        assertEquals(PipelineStates.SURFACE_MARKS, device.pipelines.single().desc.state)
    }

    @Test
    fun Execute_NoMarksOrNoFrame_BeginsNoPass() {
        pass.execute(Scene())
        began = false
        pass.execute(marked(2))
        assertEquals(emptyList<String>(), device.events)
    }

    @Test
    fun Execute_UploadsOnlyWhenAMarkOrTheSceneChanged() {
        val scene = marked(3)
        repeat(3) { pass.execute(scene) }
        assertEquals(1, events("update").size)
        assertEquals(3, events("drawIndexed").size)

        lay(scene, 5, 6)
        pass.execute(scene)
        assertEquals(2, events("update").size)

        pass.execute(marked(3))
        assertEquals(3, events("update").size)
        assertEquals("drawIndexed 18 from 0 x1", events("drawIndexed").last())
        assertEquals(1, device.inputs.size)
    }

    @Test
    fun Execute_Holes_AreOneLitDrawAfterTheSkids() {
        val scene = marked(3)
        repeat(4) { scene.surfaceMarks.hole(Vector3f(it.toFloat(), 0f, 0f), Vector3f(0f, 1f, 0f), 0.1f) }
        repeat(2) { pass.execute(scene) }
        val draws = listOf("drawIndexed 18 from 0 x1", "drawIndexed 24 from 0 x1")
        assertEquals(draws + draws, events("drawIndexed"))
        assertEquals(2, events("update").size)
        verify(exactly = 2) { sceneFrame.prepare(holeShader) }
        verify(exactly = 0) { sceneFrame.prepare(shader) }
    }

    @Test
    fun Execute_HolesWithoutTheirTexture_DrawTheSkidsOnly() {
        holeTexture = null
        val scene = marked(1)
        scene.surfaceMarks.hole(Vector3f(), Vector3f(0f, 1f, 0f), 0.1f)
        pass.execute(scene)
        assertEquals(listOf("drawIndexed 6 from 0 x1"), events("drawIndexed"))
    }

    @Test
    fun Execute_PreparingHoles_DrawsOneOfNoSizeOnce_ThenTheFirstHoleMakesNothingNew() {
        val scene = Scene()
        scene.surfaceMarks.prepareHoles()
        repeat(3) { pass.execute(scene) }
        assertEquals(listOf("drawIndexed 6 from 0 x1"), events("drawIndexed"))
        assertTrue(scene.surfaceMarks.ring(MarkKind.HOLE).vertices.all { it == 0f })
        assertEquals(0, scene.surfaceMarks.segmentCount(MarkKind.HOLE))

        scene.surfaceMarks.hole(Vector3f(), Vector3f(0f, 1f, 0f), 0.1f)
        pass.execute(scene)
        assertEquals(2, events("update").size)
        assertEquals(1, device.inputs.size)
        assertEquals(1, device.pipelines.size)
    }

    @Test
    fun Destroy_ClosesTheBuffers_AndAnotherFrameMakesNewOnes() {
        val scene = marked(1)
        pass.execute(scene)
        pass.destroy()
        assertTrue(device.inputs.single().closed && device.pipelines.single().closed)
        pass.execute(scene)
        assertEquals(2, device.inputs.size)
    }
}
