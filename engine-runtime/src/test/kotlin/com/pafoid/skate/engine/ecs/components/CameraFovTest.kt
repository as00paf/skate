package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.SceneCamera
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.atan
import kotlin.math.tan

class CameraFovTest {
    private val eps = 1e-3f
    private val portrait = 9f / 16f
    private val wide = 16f / 9f
    private val superWide = 32f / 9f
    private val fov = 60f

    /** Horizontal FOV in degrees for a vertical FOV [vertical] at [aspect]. */
    private fun horizontal(vertical: Float, aspect: Float): Float =
        Math.toDegrees(2.0 * atan(tan(Math.toRadians(vertical / 2.0)) * aspect)).toFloat()

    private val referenceHorizontal = horizontal(fov, wide)

    @Test
    fun vertical_keepsTheVerticalFovAtEveryAspect() {
        for (aspect in listOf(portrait, wide, superWide)) {
            assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.VERTICAL, aspect), eps)
        }
        // Hor+: wider screens see more on the sides
        assertTrue(horizontal(fov, superWide) > referenceHorizontal)
    }

    @Test
    fun horizontal_keepsTheReferenceHorizontalFovAtEveryAspect() {
        for (aspect in listOf(portrait, wide, superWide)) {
            val vertical = CameraFov.verticalFov(fov, FovAxis.HORIZONTAL, aspect)
            assertEquals(referenceHorizontal, horizontal(vertical, aspect), eps, "aspect $aspect")
        }
        assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.HORIZONTAL, wide), eps)
        assertTrue(CameraFov.verticalFov(fov, FovAxis.HORIZONTAL, superWide) < fov)
    }

    @Test
    fun fit_isHorPlusOnWideScreensAndVertPlusOnPortrait() {
        assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.FIT, wide), eps)
        assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.FIT, superWide), eps)
        val portraitVertical = CameraFov.verticalFov(fov, FovAxis.FIT, portrait)
        assertTrue(portraitVertical > fov)
        assertEquals(referenceHorizontal, horizontal(portraitVertical, portrait), eps)
    }

    @Test
    fun fit_neverShowsLessThanTheReferenceOnEitherAxis() {
        for (aspect in listOf(portrait, 1f, 4f / 3f, wide, 21f / 9f, superWide)) {
            val vertical = CameraFov.verticalFov(fov, FovAxis.FIT, aspect)
            assertTrue(vertical >= fov - eps, "vertical at $aspect")
            assertTrue(horizontal(vertical, aspect) >= referenceHorizontal - eps, "horizontal at $aspect")
        }
    }

    @Test
    fun referenceAspect_isWhereEveryAxisAgrees() {
        val reference = 4f / 3f
        for (axis in FovAxis.entries) {
            assertEquals(fov, CameraFov.verticalFov(fov, axis, reference, reference), eps, axis.name)
        }
    }

    @Test
    fun badAspect_fallsBackToTheReference() {
        assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.HORIZONTAL, 0f), eps)
        assertEquals(fov, CameraFov.verticalFov(fov, FovAxis.FIT, Float.NaN), eps)
    }

    private fun camera(width: Int, height: Int, axis: FovAxis = FovAxis.VERTICAL, ortho: Boolean = false) =
        CameraComponent(isOrthographic = ortho, fov = fov, fovAxis = axis).apply {
            viewportWidth = width
            viewportHeight = height
        }

    @Test
    fun ortho_twoResolutionsOfTheSameAspectShowTheSameWorldExtent() {
        for (axis in FovAxis.entries) {
            val small = camera(1280, 720, axis, ortho = true)
            val large = camera(3840, 2160, axis, ortho = true)
            assertEquals(small.orthoHalfHeight, large.orthoHalfHeight, eps, axis.name)
            assertEquals(small.orthoHalfWidth, large.orthoHalfWidth, eps, axis.name)
            val p1 = CameraFov.projection(small, Matrix4f())
            val p2 = CameraFov.projection(large, Matrix4f())
            assertTrue(p1.equals(p2, eps), axis.name)
        }
    }

    @Test
    fun ortho_defaultSizeKeepsTodaysFramingAt1080p() {
        val cam = camera(1920, 1080, ortho = true).apply { zoom = 2f }
        // The old extent was the framebuffer in pixels x zoom
        assertEquals(1080f * 2f / 2f, cam.orthoHalfHeight, eps)
        assertEquals(1920f * 2f / 2f, cam.orthoHalfWidth, eps)
    }

    @Test
    fun ortho_fitKeepsTheReferenceWidthOnPortrait() {
        val reference = camera(1920, 1080, FovAxis.FIT, ortho = true)
        val phone = camera(1080, 1920, FovAxis.FIT, ortho = true)
        assertEquals(reference.orthoHalfWidth, phone.orthoHalfWidth, eps)
        assertTrue(phone.orthoHalfHeight > reference.orthoHalfHeight)
        val ultrawide = camera(3840, 1080, FovAxis.FIT, ortho = true)
        assertEquals(reference.orthoHalfHeight, ultrawide.orthoHalfHeight, eps)
    }

    @Test
    fun ortho_horizontalKeepsTheReferenceWidthOnEveryAspect() {
        val reference = camera(1920, 1080, FovAxis.HORIZONTAL, ortho = true).orthoHalfWidth
        for ((w, h) in listOf(1080 to 1920, 3840 to 1080)) {
            assertEquals(reference, camera(w, h, FovAxis.HORIZONTAL, ortho = true).orthoHalfWidth, eps)
        }
    }

    @Test
    fun perspective_verticalProjectionIsUnchanged() {
        val cam = camera(2560, 1080).apply { zoom = 0.8f }
        val fovY = Math.toRadians(fov.toDouble()).toFloat() * 0.8f
        val before = Matrix4f().perspective(fovY, cam.aspectRatio, cam.nearPlane, cam.farPlane)
        assertTrue(CameraFov.projection(cam, Matrix4f()).equals(before, eps))
    }

    @Test
    fun perspective_projectionUsesTheAxisFov() {
        val cam = camera(1080, 1920, FovAxis.FIT)
        val expected = Matrix4f().perspective(
            Math.toRadians(CameraFov.verticalFov(fov, FovAxis.FIT, cam.aspectRatio).toDouble()).toFloat(),
            cam.aspectRatio, cam.nearPlane, cam.farPlane,
        )
        assertTrue(CameraFov.projection(cam, Matrix4f()).equals(expected, eps))
        assertEquals(CameraFov.verticalFov(fov, FovAxis.FIT, cam.aspectRatio), cam.verticalFovDegrees, eps)
    }

    @Test
    fun editorCreatedCameras_areFitAt16by9() {
        for (cam in listOfNotNull(
            CameraComponent.editorDefault(),
            ComponentType.CAMERA.instantiate() as CameraComponent,
            SceneCamera.create().getComponent<CameraComponent>(),
        )) {
            assertEquals(FovAxis.FIT, cam.fovAxis)
            assertEquals(16f / 9f, cam.referenceAspect, eps)
        }
    }

    @Test
    fun existingScenes_withoutTheNewFieldsKeepTodaysFraming() {
        val serializer = Serializer()
        val encoded = serializer.encode<Component>(CameraComponent(fov = 70f))
        val current = serializer.json.parseToJsonElement(encoded).jsonObject
        val legacy = JsonObject(current - setOf("fovAxis", "referenceAspect", "orthoSize"))

        val legacyText = serializer.json.encodeToString(JsonObject.serializer(), legacy)
        val decoded = serializer.decode<Component>(legacyText) as CameraComponent

        assertEquals(FovAxis.VERTICAL, decoded.fovAxis)
        assertEquals(CameraFov.DEFAULT_ORTHO_SIZE, decoded.orthoSize, eps)
        assertEquals(70f, decoded.fov, eps)
    }

    @Test
    fun newFields_roundTrip() {
        val serializer = Serializer()
        val cam = CameraComponent(fovAxis = FovAxis.HORIZONTAL, referenceAspect = 4f / 3f, orthoSize = 12f)
        val decoded = serializer.decode<Component>(serializer.encode<Component>(cam)) as CameraComponent
        assertEquals(FovAxis.HORIZONTAL, decoded.fovAxis)
        assertEquals(4f / 3f, decoded.referenceAspect, eps)
        assertEquals(12f, decoded.orthoSize, eps)
    }
}
