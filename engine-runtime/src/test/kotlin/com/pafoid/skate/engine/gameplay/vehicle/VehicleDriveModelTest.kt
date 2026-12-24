package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.VehicleControls
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class VehicleDriveModelTest {
    private val model = VehicleDriveModel()
    private val input = VehicleControls()
    private val motion = VehicleMotion().apply { maxSteerAngle = 0.5f }
    private val config = VehicleDriveConfig()
    private val out = VehicleControls()

    private fun step(count: Int = 1, before: (Int) -> Unit = {}): VehicleControls {
        repeat(count) {
            before(it)
            model.update(input, motion, config, DT, out)
        }
        return out
    }

    @Test
    fun Steering_FollowsTheInputAtItsRates() {
        config.steerRate = 3f
        config.steerReturnRate = 6f
        input.steering = 1f

        assertEquals(0.05f, step().steering, 1e-4f)
        assertEquals(1f, step(30).steering, 1e-4f)
        input.steering = 0f
        assertEquals(0.9f, step().steering, 1e-4f)
    }

    @Test
    fun Steering_TurnsLess_TheFasterTheVehicleGoes() {
        input.steering = 1f
        val shares = listOf(0f, 10f, 22f, 60f).map { speed ->
            motion.forwardSpeed = speed
            step(60).steering
        }

        assertEquals(1f, shares[0], 1e-4f)
        assertEquals(shares.sortedDescending(), shares)
        assertEquals(0.1f, shares[3], 1e-4f)
    }

    @Test
    fun Steering_WithoutACurveOrRates_IsTheInput() {
        config.steerRate = 0f
        config.steerSpeedCurve.clear()
        motion.forwardSpeed = 50f
        input.steering = -0.7f

        assertEquals(-0.7f, step().steering, 1e-4f)
    }

    @Test
    fun DriftHelp_TurnsIntoTheSlide_PastItsAngleOnly() {
        motion.forwardSpeed = 20f
        motion.slideAngle = Math.toRadians(7.0).toFloat()
        assertEquals(0f, step().steering)

        motion.slideAngle = Math.toRadians(28.0).toFloat()
        assertEquals(0.5f * Math.toRadians(20.0).toFloat() / 0.5f, step().steering, 1e-3f)
        motion.slideAngle = -motion.slideAngle
        assertTrue(step().steering < 0f)
        config.driftHelp = 0f
        assertEquals(0f, step().steering)
    }

    @Test
    fun TractionControl_CutsASpinningWheel_AndGivesTheThrottleBack() {
        input.throttle = 1f
        assertEquals(1f, step(10).throttle)

        motion.spinSlip = 1f
        assertTrue(step(30).throttle < 0.1f)
        motion.spinSlip = 0f
        assertEquals(1f, step(60).throttle)
    }

    @Test
    fun TractionControl_SmoothsASlipThatSwingsEveryStep() {
        input.throttle = 1f
        var previous = 1f
        var largest = 0f
        step(60) {
            if (it > 0) largest = maxOf(largest, abs(out.throttle - previous))
            previous = if (it > 0) out.throttle else 1f
            motion.spinSlip = if (it % 2 == 0) 4f else 0f
        }

        assertTrue(largest < 0.08f, "throttle moved by $largest in one step")
    }

    @Test
    fun TractionControl_WorksInReverse_AndByStrength() {
        input.throttle = -1f
        motion.spinSlip = 1f
        assertTrue(step(30).throttle in -0.1f..0f)

        config.tractionControl = 0f
        assertEquals(-1f, step().throttle)
    }

    @Test
    fun AntiLock_EasesTheBrake_AndReleasesALockedWheel() {
        motion.forwardSpeed = 20f
        input.brake = 1f
        assertEquals(1f, step().brake)

        motion.lockSlip = 0.5f
        assertTrue(step(30).brake < 0.1f)
        motion.lockFreeBrake = 0f
        assertEquals(0f, step().brake)
        config.antiLock = 0f
        assertEquals(1f, step().brake)
    }

    @Test
    fun AntiLock_LeavesTheBrakeAlone_AtWalkingPace() {
        motion.forwardSpeed = 1f
        motion.lockSlip = 1f
        motion.lockFreeBrake = 0f
        input.brake = 1f

        assertEquals(1f, step(30).brake)
    }

    @Test
    fun HandBrake_PassesUnchanged() {
        motion.forwardSpeed = 20f
        motion.lockSlip = 1f
        input.handBrake = 1f

        assertEquals(1f, step(30).handBrake)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
