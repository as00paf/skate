package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CameraAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class CameraManagerFrameSizeTest {
    private val events = EventSystem()
    private val manager = CameraManager(events)

    private fun sceneWith(camera: CameraComponent) = Scene().apply {
        addChild(GameObject("Camera").addComponent(camera).addComponent(Transform()))
    }

    private fun assertProjectionAspect(expected: Float, camera: CameraComponent) =
        assertEquals(expected, camera.projection.m11() / camera.projection.m00(), 1e-3f)

    @ParameterizedTest
    @CsvSource("2244, 1008", "2520, 1080", "1080, 1920")
    fun FrameSize_ASceneSwitch_GivesTheNewScenesCameraTheFramesAspect(width: Int, height: Int) {
        val first = CameraComponent(isDefault = true)
        val second = CameraComponent(isDefault = true)
        manager.init(sceneWith(first))
        manager.resizeFrame(width, height)

        manager.init(sceneWith(second))
        manager.update(0f)

        assertSame(second, manager.camera)
        assertProjectionAspect(width.toFloat() / height, second)
    }

    @ParameterizedTest
    @CsvSource("2244, 1008", "2520, 1080", "1080, 1920")
    fun FrameSize_SetCamera_GivesTheCameraTheFramesAspect(width: Int, height: Int) {
        val next = CameraComponent()
        manager.resizeFrame(width, height)

        events.publish(CameraAction.SetCamera(next, Transform()))
        manager.update(0f)

        assertSame(next, manager.camera)
        assertProjectionAspect(width.toFloat() / height, next)
    }

    @Test
    fun FrameSize_AssigningTheCamera_FitsItsProjectionBeforeTheNextUpdate() {
        val next = CameraComponent()
        manager.resizeFrame(2244, 1008)

        manager.camera = next

        assertProjectionAspect(2244f / 1008f, next)
    }

    @Test
    fun FrameSize_AResizeWhileASecondCameraIsActive_ReachesBothCameras() {
        val first = manager.camera
        val second = CameraComponent()
        manager.resizeFrame(1280, 720)
        manager.camera = second

        manager.resizeFrame(2520, 1080)
        manager.update(0f)
        assertProjectionAspect(2520f / 1080f, second)

        manager.camera = first
        manager.update(0f)
        assertProjectionAspect(2520f / 1080f, first)
    }

    @Test
    fun FrameSize_BeforeTheFirstResize_CamerasKeepTheirOwnSize() {
        val own = CameraComponent().apply {
            viewportWidth = 800
            viewportHeight = 600
        }

        manager.camera = own

        assertEquals(800 to 600, own.viewportWidth to own.viewportHeight)
    }

    @Test
    fun FrameSize_AnEmptyFrame_LeavesTheActiveCamerasAspect() {
        manager.resizeFrame(2244, 1008)

        manager.resizeFrame(0, 0)

        assertEquals(2244f / 1008f, manager.camera.aspectRatio)
    }
}
