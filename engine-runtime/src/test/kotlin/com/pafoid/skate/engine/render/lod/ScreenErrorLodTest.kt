package com.pafoid.skate.engine.render.lod

import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FovAxis
import com.pafoid.skate.engine.render.vegetation.VegetationLod
import com.pafoid.skate.engine.render.water.WaterLod
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ScreenErrorLodTest {
    private val scale = ScreenErrorLod.projectionScale(1080, 45f)

    @Test
    fun ProjectionScale_IsHalfHeightOverTanHalfFov() {
        assertEquals(1080f / (2f * kotlin.math.tan(Math.toRadians(22.5)).toFloat()), scale, 1e-3f)
    }

    @Test
    fun ProjectionScale_FromCamera_UsesTheProjectedVerticalFov_NotTheAuthoredOne() {
        // Portrait FIT camera: the projection widens the vertical FOV past the authored 60 degrees
        val portrait = CameraComponent(fov = 60f, fovAxis = FovAxis.FIT)
        portrait.viewportWidth = 1080
        portrait.viewportHeight = 1920
        val vertical = portrait.verticalFovDegrees
        assertTrue(vertical > 90f, "FIT at 9:16 sees more vertically: $vertical")
        val fromCamera = ScreenErrorLod.projectionScale(portrait)
        assertEquals(ScreenErrorLod.projectionScale(1920, portrait.verticalFovDegrees), fromCamera, 1e-3f)
        val rawFovScale = ScreenErrorLod.projectionScale(1920, 60f)
        assertTrue(fromCamera < rawFovScale * 0.6f, "fewer pixels per metre than the raw fov says")

        // Zoom is part of the projection too
        val zoomed = CameraComponent(fov = 60f, zoom = 0.5f)
        assertEquals(ScreenErrorLod.projectionScale(1080, 30f), ScreenErrorLod.projectionScale(zoomed), 1e-3f)

        // Vegetation reads the same projected FOV
        assertEquals(1f / kotlin.math.tan(Math.toRadians(portrait.verticalFovDegrees / 2.0)).toFloat(),
            VegetationLod.projectionScale(portrait.verticalFovRadians), 1e-4f)
    }

    @Test
    fun Select_CoarsensWithDistance_AndNeverSkipsALevelThatFails() {
        val errors = floatArrayOf(0f, 0.05f, 0.15f)
        assertEquals(0, ScreenErrorLod.select(errors, 1f, scale, 2f))
        assertEquals(2, ScreenErrorLod.select(errors, 500f, scale, 2f))
        val levels = (1..200).map { ScreenErrorLod.select(errors, it.toFloat(), scale, 2f) }
        assertTrue(levels.zipWithNext().all { (a, b) -> b >= a }, "monotonic: $levels")
        // Level 2 passing but level 1 failing never picks level 2
        assertEquals(0, ScreenErrorLod.select(floatArrayOf(0f, 10f, 0f), 50f, scale, 2f))
    }

    @Test
    fun WaterLod_FlatWaterCoarsensSoonerThanSwell() {
        val flat = WaterLod.errors(0.5f, 0f)
        val swell = WaterLod.errors(0.5f, 1f)
        assertEquals(0f, flat[0])
        assertTrue(flat[2] < swell[2])
        val d = 40f
        assertTrue(WaterLod.select(flat, d, scale) >= WaterLod.select(swell, d, scale))
    }
}
