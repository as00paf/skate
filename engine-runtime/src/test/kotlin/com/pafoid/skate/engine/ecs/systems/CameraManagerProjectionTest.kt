package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CameraManagerProjectionTest {

    private fun project(camera: CameraComponent): CameraComponent {
        CameraManager(EventSystem()).apply {
            init(Scene())
            this.camera = camera
            update(0f)
        }
        return camera
    }

    private fun assertMatrix(expected: Matrix4f, actual: Matrix4f) =
        assertTrue(expected.equals(actual, 1e-5f), "expected\n$expected\nbut was\n$actual")

    @Test
    fun CameraProjection_Perspective_UsesTheViewportAspectAndPlanes() {
        val camera = project(CameraComponent(fov = 60f, nearPlane = 0.5f, farPlane = 200f).apply {
            viewportWidth = 2520
            viewportHeight = 1080
        })

        val expected = Matrix4f().perspective(Math.toRadians(60.0).toFloat(), 2520f / 1080f, 0.5f, 200f)
        assertMatrix(expected, camera.projection)
    }

    @Test
    fun CameraProjection_ZeroViewportHeight_FallsBackTo16By9() {
        val camera = project(CameraComponent().apply { viewportHeight = 0 })

        assertEquals(16f / 9f, camera.aspectRatio, 1e-6f)
        assertMatrix(Matrix4f().perspective(Math.toRadians(45.0).toFloat(), 16f / 9f, 0.1f, 1000f), camera.projection)
    }

    @Test
    fun CameraProjection_PerspectiveZoom_ScalesTheFieldOfView() {
        val wide = project(CameraComponent(zoom = 1f))
        val narrow = project(CameraComponent(zoom = 0.5f))

        assertTrue(narrow.projection.m11() > wide.projection.m11(), "a zoom below 1 narrows the view")
    }

    @Test
    fun CameraProjection_Orthographic_SpansOrthoSizeTimesZoomAtAnyResolution() {
        // The extent is orthoSize (half height in metres) x zoom, not the framebuffer in pixels
        for ((w, h) in listOf(800 to 600, 1600 to 1200)) {
            val camera = project(CameraComponent(isOrthographic = true, zoom = 2f, orthoSize = 5f).apply {
                viewportWidth = w
                viewportHeight = h
            })

            // Half extents: (5 * 2 * 4/3, 5 * 2)
            val corner = camera.projection.transformProject(Vector3f(10f * 4f / 3f, 10f, -1f))
            assertEquals(1f, corner.x, 1e-5f)
            assertEquals(1f, corner.y, 1e-5f)
        }
    }

    @Test
    fun CameraProjection_InverseProjection_UndoesTheProjection() {
        val camera = project(CameraComponent(fov = 70f))

        assertMatrix(Matrix4f(), Matrix4f(camera.projection).mul(camera.inverseProjection))
    }
}
