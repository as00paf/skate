package com.pafoid.skate.engine.gameplay.vehicle

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class DrivingLineTest {
    private fun circle(radius: Float, points: Int): DrivingLine = requireNotNull(
        DrivingLine.through(
            (0 until points).map { (2.0 * PI * it / points).toFloat() }
                .map { Vector3f(radius * cos(it), 0f, -radius * sin(it)) },
            loop = true,
        ),
    )

    private fun straight(length: Float): DrivingLine =
        requireNotNull(DrivingLine.through(listOf(Vector3f(), Vector3f(0f, 0f, length)), loop = false))

    @Test
    fun DrivingLine_LoopThroughACircle_KeepsItsLengthAndRadius() {
        val line = circle(radius = 20f, points = 12)
        assertEquals(2f * PI.toFloat() * 20f, line.length, 0.5f)
        for (i in 0..60) assertEquals(1f / 20f, abs(line.bendAt(i * 2f)), 0.01f, "at ${i * 2f} m")
        assertEquals(0f, line.pointAt(line.length + 5f).distance(line.pointAt(5f)), 1e-3f)
    }

    @Test
    fun DrivingLine_Nearest_FindsThePlaceAgainAlsoAcrossTheStart() {
        val line = circle(radius = 20f, points = 12)
        for (at in listOf(0.5f, 30f, line.length - 0.5f)) {
            assertEquals(at, line.nearest(line.pointAt(at)), 0.05f)
            assertEquals(at, line.nearest(line.pointAt(at), line.wrap(at + 5f), 10f), 0.05f)
        }
    }

    @Test
    fun DrivingLine_WithTooFewDifferentPoints_IsNull() {
        val point = Vector3f(1f, 0f, 1f)
        assertNull(DrivingLine.through(listOf(point, Vector3f(point)), loop = false))
        assertNull(DrivingLine.through(listOf(point, Vector3f(), Vector3f(point)), loop = true))
    }

    @Test
    fun AllowedSpeed_LeavesRoomToBrakeForTheEndOfThePath() {
        val line = straight(200f)
        val driver = DriverLimits(grip = 1f, skill = 1f)
        val halfway = VehicleDriverModel.allowedSpeed(line, 100f, 0f, 40f, driver)
        assertEquals(sqrt(2f * driver.braking * 99f), halfway, 0.1f)
        assertEquals(0f, VehicleDriverModel.allowedSpeed(line, 200f, 0f, 5f, driver))
    }

    @Test
    fun AllowedSpeed_InABend_FollowsGripAndSkill() {
        val line = circle(radius = 20f, points = 12)
        fun speed(grip: Float, skill: Float, side: Float = 0f) =
            VehicleDriverModel.allowedSpeed(line, 10f, side, 10f, DriverLimits(grip, skill))
        assertEquals(sqrt(DriverLimits(1f, 1f).cornering * 20f), speed(1f, 1f), 1f)
        assertEquals(sqrt(DriverLimits(1f, 1f).cornering * 15f), speed(1f, 1f, side = 5f), 1f)
        assertTrue(speed(0.3f, 1f) < speed(1f, 0f) && speed(1f, 0f) < speed(1f, 1f))
    }

    @Test
    fun WheelAngle_TurnsTowardsThePointAndGoesToFullLockForOneBehind() {
        fun angle(x: Float, z: Float) = VehicleDriverModel.wheelAngle(Vector3f(), 0f, Vector3f(x, 0f, z), 2.5f, 0.5f)
        assertTrue(angle(2f, 10f) > 0f && angle(-2f, 10f) < 0f)
        assertEquals(0.5f, angle(1f, -10f))
        assertEquals(-0.5f, angle(-1f, -10f))
    }
}
