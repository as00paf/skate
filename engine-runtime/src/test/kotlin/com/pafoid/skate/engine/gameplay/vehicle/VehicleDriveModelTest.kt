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

    private fun slide(degrees: Double, seconds: Float = 0.5f): VehicleControls {
        motion.forwardSpeed = 20f
        motion.slideAngle = Math.toRadians(degrees).toFloat()
        return step((seconds / DT).toInt())
    }

    @Test
    fun DriftHelp_TurnsIntoTheSlide_PastItsAngleOnly() {
        assertEquals(0f, slide(7.0).steering)

        val wheels = slide(20.0).steering * motion.maxSteerAngle
        assertTrue(wheels > motion.slideAngle, "the wheels point past the motion ($wheels), so the slide closes")
        model.reset()
        assertTrue(slide(-20.0).steering < 0f)
        config.driftHelp = 0f
        assertEquals(0f, step().steering)
    }

    @Test
    fun HandBrake_TakesTheRearGrip_OnTheMoveOnly() {
        input.handBrake = 1f
        motion.forwardSpeed = 2f
        assertEquals(1f, step().rearGrip)

        motion.forwardSpeed = 20f
        assertTrue(step().rearGrip < config.driftGrip)
        config.driftGrip = 1f
        assertEquals(1f, step(60).rearGrip)
    }

    @Test
    fun Drift_LastsWhileThrottleAndSteeringHoldIt() {
        fun gripAfterHandBrake(throttle: Float, steering: Float): Float {
            model.reset()
            input.throttle = 0f
            input.steering = -1f
            input.handBrake = 1f
            slide(20.0)
            input.throttle = throttle
            input.steering = steering
            input.handBrake = 0f
            return slide(20.0).rearGrip
        }

        assertEquals(config.driftGrip, gripAfterHandBrake(1f, -1f), 1e-3f)
        assertEquals(config.driftGrip, gripAfterHandBrake(1f, 1f), 1e-3f, "steering against it")
        assertEquals(1f, gripAfterHandBrake(0f, -1f), 1e-3f, "off the throttle")
        assertEquals(1f, gripAfterHandBrake(1f, 0f), 1e-3f, "steering centred")
    }

    @Test
    fun Drift_WiderThanAsked_GetsItsGripBack() {
        input.throttle = 1f
        input.steering = -1f
        input.handBrake = 1f
        slide(20.0)

        assertTrue(slide(45.0).rearGrip > 0.9f)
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

    /** Brakes a wheel with [grip], the brake its tyre can carry; returns the slip ratio at the end. */
    private fun brakeWheel(wheel: WheelMotion, grip: Float, steps: Int): Float {
        repeat(steps) {
            val index = motion.wheels.indexOf(wheel)
            step()
            val braked = (wheel.spin - out.brake * out.brakeShare(index) / wheel.brakePerSpin).coerceAtLeast(0f)
            wheel.spin = (braked + grip / wheel.brakePerSpin).coerceAtMost(wheel.rollingSpin)
        }
        return 1f - wheel.spin / wheel.rollingSpin
    }

    private fun rollingWheels(count: Int) {
        motion.forwardSpeed = 20f
        motion.resetWheels(count)
        motion.wheels.forEach {
            it.rollingSpin = 60f
            it.spin = 60f
            it.brakePerSpin = 0.05f
        }
        input.brake = 1f
    }

    @Test
    fun AntiLock_HoldsTheSlip_OfTheWheelThatSlipsOnly() {
        rollingWheels(4)

        assertEquals(config.antiLockSlip, brakeWheel(motion.wheels[2], grip = 0.4f, steps = 30), 1e-3f)
        assertEquals(0.4f, out.brakeShare(2), 1e-3f)
        assertEquals(listOf(1f, 1f, 1f), listOf(0, 1, 3).map { out.brakeShare(it) })
        assertEquals(0.7f, brakeWheel(motion.wheels[2], grip = 0.7f, steps = 30).let { out.brakeShare(2) }, 1e-3f)
    }

    @Test
    fun AntiLock_ReleasesALockedWheel_AndWorksByStrength() {
        rollingWheels(1)
        motion.wheels[0].spin = 0f

        assertEquals(0f, step().brakeShare(0))
        config.antiLock = 0f
        assertEquals(1f, step().brakeShare(0))
    }

    @Test
    fun AntiLock_LeavesTheBrakeAlone_AtWalkingPace() {
        rollingWheels(1)
        motion.forwardSpeed = 1f
        motion.wheels[0].spin = 0f

        assertEquals(1f, step(30).brakeShare(0))
    }

    @Test
    fun HandBrake_PassesUnchanged() {
        motion.forwardSpeed = 20f
        rollingWheels(1)
        motion.wheels[0].spin = 0f
        input.handBrake = 1f

        assertEquals(1f, step(30).handBrake)
    }

    private companion object {
        const val DT = 1f / 60f
    }
}
