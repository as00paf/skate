package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.RenderResources
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.renderer.Renderer
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.renderer.passes.RenderPass
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.ui.UiDrawList
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class RendererCaptureTest {

    private class Frame(val camera: CameraComponent, val transform: Transform, val debug: Boolean, val outline: Boolean, val picking: Boolean, val uiQuads: Int)

    private val ui = UiDrawList()
    private val enabled = mutableMapOf("debug" to true, "outline" to true, "picking" to true)
    private val frames = ArrayList<Frame>()
    private val cameraManager = CameraManager(EventSystem())
    private val gameCamera = cameraManager.camera
    private val gameTransform = cameraManager.transform
    private val debugRenderer = mockk<DebugRenderer>(relaxed = true)
    private val graph = mockk<RenderGraph>(relaxed = true)
    private var failFrame = false

    private val resources = mockk<RenderResources>(relaxed = true).also { res ->
        val frameBuffer = mockk<FrameBuffer>(relaxed = true)
        every { frameBuffer.width } returns 640
        every { frameBuffer.height } returns 480
        every { res.frameBuffer } returns frameBuffer
        every { res.renderGraph } returns graph
        every { res.renderers.debug } returns debugRenderer
        val renderer2D = mockk<Renderer2D>(relaxed = true)
        every { renderer2D.ui } returns ui
        every { res.renderPasses.geometry.renderer2D } returns renderer2D
        stubEnabled(res.renderPasses.debug, "debug")
        stubEnabled(res.renderPasses.selectionOutline, "outline")
        stubEnabled(res.renderPasses.picking, "picking")
        every { graph.execute(any()) } answers {
            frames += Frame(
                cameraManager.camera, cameraManager.transform, enabled.getValue("debug"), enabled.getValue("outline"),
                enabled.getValue("picking"), ui.quadCount,
            )
            if (failFrame) error("pass failed")
        }
    }

    private val renderer = Renderer(resources, cameraManager, device = { mockk<RhiDevice>(relaxed = true) })

    private fun stubEnabled(pass: RenderPass, key: String) {
        every { pass.isEnabled } answers { enabled.getValue(key) }
        every { pass.isEnabled = any() } answers { enabled[key] = firstArg() }
    }

    @Test
    fun NoCapture_RendersTheEditorFrameUnchanged() {
        renderer.render(Scene())

        val frame = frames.single()
        assertSame(gameCamera, frame.camera)
        assertTrue(frame.debug && frame.outline && frame.picking)
        verify(exactly = 0) { debugRenderer.beginFrame() }
    }

    @Test
    fun Capture_HidesEditorOverlaysForTheFrame_AndRestoresThemAfter() {
        renderer.capture = CaptureView()
        renderer.render(Scene())

        val frame = frames.single()
        assertEquals(listOf(false, false, false), listOf(frame.debug, frame.outline, frame.picking))
        assertEquals(mapOf("debug" to true, "outline" to true, "picking" to true), enabled)
        // The debug pass did not run, so its lines are aged here
        verify(exactly = 1) { debugRenderer.beginFrame() }
    }

    @Test
    fun Capture_KeepsOverlaysTheUserDisabled_Disabled() {
        enabled["debug"] = false
        renderer.capture = CaptureView()
        renderer.render(Scene())

        assertEquals(false, enabled["debug"])
        verify(exactly = 0) { debugRenderer.beginFrame() }
    }

    @Test
    fun Capture_FromAFreeCamera_SwapsTheCameraForTheFrameOnly() {
        renderer.capture = CaptureView(CaptureCamera.Free(Vector3f(1f, 2f, 3f), fov = 40f))
        renderer.render(Scene())

        val frame = frames.single()
        assertNotSame(gameCamera, frame.camera)
        assertEquals(40f, frame.camera.fov)
        assertEquals(640f / 480f, frame.camera.aspectRatio)
        assertEquals(Vector3f(1f, 2f, 3f), frame.transform.worldMatrix.getTranslation(Vector3f()))
        assertSame(gameCamera, cameraManager.camera)
        assertSame(gameTransform, cameraManager.transform)
    }

    @Test
    fun Capture_FromACameraEntity_UsesItsLens() {
        val go = GameObject("Cam").addComponent(CameraComponent(fov = 33f)).addComponent(Transform())
        renderer.capture = CaptureView(CaptureCamera.Entity(go))
        renderer.render(Scene())

        assertEquals(33f, frames.single().camera.fov)
        assertSame(gameCamera, cameraManager.camera)
    }

    @Test
    fun Capture_FromTheGameCamera_KeepsIt_AtTheFrameAspect() {
        renderer.resize(640, 480)
        val switchedIn = CameraComponent()
        cameraManager.camera = switchedIn
        renderer.capture = CaptureView(CaptureCamera.Game)
        renderer.render(Scene())

        assertSame(switchedIn, frames.single().camera)
        assertEquals(640f / 480f, switchedIn.projection.m11() / switchedIn.projection.m00(), 1e-4f)
    }

    @Test
    fun Capture_FromAnotherCamera_LeavesTheGameCameraItsFrameSize() {
        renderer.resize(640, 480)
        renderer.capture = CaptureView(CaptureCamera.Free(Vector3f(1f, 2f, 3f)))
        renderer.render(Scene())

        assertSame(gameCamera, cameraManager.camera)
        assertEquals(640 to 480, gameCamera.viewportWidth to gameCamera.viewportHeight)
    }

    @Test
    fun ChangingMsaa_GivesTheActiveCameraTheFrameSize() {
        renderer.resizeFrameBufferWithMsaa(640, 480, 4)

        assertEquals(640 to 480, gameCamera.viewportWidth to gameCamera.viewportHeight)
    }

    @Test
    fun Capture_WithoutUi_DropsTheFramesUiQuads_WithUiKeepsThem() {
        ui.drawQuad(0f, 0f, 10f, 10f, 1f, 1f, 1f, 1f)
        renderer.capture = CaptureView(ui = true)
        renderer.render(Scene())
        renderer.capture = CaptureView(ui = false)
        renderer.render(Scene())

        assertEquals(listOf(1, 0), frames.map { it.uiQuads })
    }

    @Test
    fun Capture_RestoresCameraAndOverlays_WhenAPassThrows() {
        failFrame = true
        renderer.capture = CaptureView(CaptureCamera.Free(Vector3f(0f, 5f, 0f)))

        assertThrows<IllegalStateException> { renderer.render(Scene()) }

        assertSame(gameCamera, cameraManager.camera)
        assertSame(gameTransform, cameraManager.transform)
        assertEquals(mapOf("debug" to true, "outline" to true, "picking" to true), enabled)
    }
}
