package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.TransmissionMode
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.defaultLateralFriction
import com.pafoid.skate.engine.ecs.components.defaultLongitudinalFriction
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-19c: the drivetrain pieces of the engine's vehicle model, against the values Jolt's code gives. */
class VehicleDrivetrainModelTest {

    @Test
    fun linearCurve_InterpolatesAndHoldsItsEnds_LikeJolt() {
        val curve = listOf(CurvePoint(0f, 0.8f), CurvePoint(0.66f, 1f), CurvePoint(1f, 0.8f))

        assertEquals(0.8f, LinearCurves.value(curve, -1f))
        assertEquals(0.9f, LinearCurves.value(curve, 0.33f), 1e-5f)
        assertEquals(1f, LinearCurves.value(curve, 0.66f), 1e-6f)
        assertEquals(0.9f, LinearCurves.value(curve, 0.83f), 1e-5f)
        assertEquals(0.8f, LinearCurves.value(curve, 5f))
        assertEquals(0f, LinearCurves.value(emptyList(), 1f))
    }

    @Test
    fun defaultTyreCurves_GripPeaksAtSmallSlip_ThenSlides() {
        val longitudinal = defaultLongitudinalFriction()
        val lateral = defaultLateralFriction()

        assertEquals(0f, LinearCurves.value(longitudinal, 0f), "no slip, no force")
        assertEquals(0.6f, LinearCurves.value(longitudinal, 0.03f), 1e-5f)
        assertEquals(1.2f, LinearCurves.value(longitudinal, 0.06f), 1e-6f, "peak grip at 6 % slip")
        assertEquals(1f, LinearCurves.value(longitudinal, 1f), "a locked or spinning wheel slides")
        assertEquals(1.2f, LinearCurves.value(lateral, 3f), 1e-6f, "peak side grip at 3 degrees")
        assertEquals(1.1f, LinearCurves.value(lateral, 11.5f), 1e-5f)
        assertEquals(1f, LinearCurves.value(lateral, 90f))
    }

    @Test
    fun engineTorque_FollowsTheCurveAgainstRpmOverMaxRpm() {
        val engine = VehicleEngine(maxTorque = 500f, maxRpm = 6000f)

        assertEquals(500f, VehicleDrivetrainModel.engineTorque(engine, 3960f, 1f), 1e-3f)
        assertEquals(200f, VehicleDrivetrainModel.engineTorque(engine, 0f, 0.5f), 1e-3f)
        assertEquals(0f, VehicleDrivetrainModel.engineTorque(engine, 3000f, 0f))
    }

    @Test
    fun rpm_FromWheelSpeedThroughGearAndDifferential() {
        // 10 rad/s at the wheels through 2nd (1.78) and a 3.42 differential
        val rpm = 10f * 1.78f * 3.42f * VehicleDrivetrainModel.ANGULAR_VELOCITY_TO_RPM

        assertEquals(581.3f, rpm, 0.1f)
        val engine = VehicleEngine()
        assertEquals(1000f, VehicleDrivetrainModel.clampRpm(engine, rpm), "never below idle")
        assertEquals(6000f, VehicleDrivetrainModel.clampRpm(engine, 9000f), "never past the red line")
        assertEquals(4000f * (1f - 0.2f * 0.1f), VehicleDrivetrainModel.dampedRpm(engine, 4000f, 0.1f), 1e-2f)
    }

    @Test
    fun torqueRatio_SplitsEvenly_ThenSendsTorqueToTheSlowerWheel() {
        val d = VehicleDifferential(limitedSlipRatio = 1.4f)

        assertArrayEquals(floatArrayOf(0.5f, 0.5f), VehicleDrivetrainModel.torqueRatio(d, 10f, 10f), 1e-6f)
        // Right wheel 20 % faster: half of the way to the limit, so a quarter moves to the slower left wheel
        assertArrayEquals(floatArrayOf(0.75f, 0.25f), VehicleDrivetrainModel.torqueRatio(d, 10f, 12f), 1e-5f)
        assertArrayEquals(floatArrayOf(1f, 0f), VehicleDrivetrainModel.torqueRatio(d, 10f, 20f), 1e-6f)
        assertArrayEquals(floatArrayOf(0f, 1f), VehicleDrivetrainModel.torqueRatio(d, 20f, 10f), 1e-6f)
        val open = VehicleDifferential(leftRightSplit = 0.3f, limitedSlipRatio = Float.MAX_VALUE)
        assertArrayEquals(floatArrayOf(0.7f, 0.3f), VehicleDrivetrainModel.torqueRatio(open, 1f, 50f), 1e-6f)
    }

    @Test
    fun solveLinear_SolvesWithPivoting_AndRejectsSingular() {
        val a = arrayOf(floatArrayOf(0f, 2f, 1f), floatArrayOf(1f, 1f, 0f), floatArrayOf(3f, 0f, 1f))
        val b = floatArrayOf(5f, 3f, 6f)

        assertTrue(VehicleDrivetrainModel.solveLinear(a, b))
        assertArrayEquals(floatArrayOf(1.4f, 1.6f, 1.8f), b, 1e-5f)
        assertFalse(VehicleDrivetrainModel.solveLinear(arrayOf(floatArrayOf(1f, 2f), floatArrayOf(2f, 4f)), floatArrayOf(1f, 2f)))
    }

    @Test
    fun autoTransmission_PicksFirst_ShiftsAtItsRpm_AndWaitsOutTheClutch() {
        // Times exact in binary, so no timer lands a step early or late by rounding
        val t = VehicleTransmission(switchTime = 0.5f, clutchReleaseTime = 0.25f, switchLatency = 0.5f)
        val s = TransmissionState()
        val dt = 0.125f

        s.update(t, dt, 1000f, 1f, canShiftUp = true)
        assertEquals(1, s.gear, "throttle from neutral selects first")
        assertEquals(0f, s.clutchFriction)
        s.update(t, dt, 3000f, 1f, true)
        assertEquals(0.5f, s.clutchFriction, "the clutch releases over clutchReleaseTime")
        repeat(2) { s.update(t, dt, 3000f, 1f, true) }
        assertEquals(1f, s.clutchFriction)
        s.update(t, dt, 4100f, 1f, true)
        assertEquals(1, s.gear, "no upshift during the latency after the clutch engaged")
        repeat(2) { s.update(t, dt, 3900f, 1f, true) }
        s.update(t, dt, 4100f, 1f, true)
        assertEquals(2, s.gear, "upshift above shiftUpRpm")
        assertEquals(0f, s.clutchFriction)
        s.update(t, dt, 4100f, 1f, canShiftUp = false)
        assertEquals(2, s.gear)
        s.update(t, dt, 1000f, -1f, true)
        assertEquals(-1, s.gear, "a negative throttle selects reverse")
        assertEquals(-2.9f, s.ratio(t))
    }

    @Test
    fun autoTransmission_ShiftsDownBelowItsRpm_ButNotOutOfFirstUnderThrottle() {
        val t = VehicleTransmission(switchTime = 0f, clutchReleaseTime = 0f, switchLatency = 0f)
        val s = TransmissionState()
        s.update(t, 0.1f, 1000f, 1f, true)
        s.update(t, 0.1f, 4500f, 1f, true)
        s.update(t, 0.1f, 4500f, 1f, true)
        assertEquals(3, s.gear)

        s.update(t, 0.1f, 1500f, 1f, true)
        s.update(t, 0.1f, 1500f, 1f, true)
        s.update(t, 0.1f, 1500f, 1f, true)

        assertEquals(1, s.gear)
        s.update(t, 0.1f, 1500f, 0f, true)
        assertEquals(0, s.gear, "without throttle it drops to neutral")
    }

    @Test
    fun manualTransmission_KeepsItsGear_AndShiftsOneStepWithinRange() {
        val t = VehicleTransmission(mode = TransmissionMode.MANUAL, gearRatios = mutableListOf(3f, 2f))
        val s = TransmissionState()

        s.update(t, 0.1f, 5000f, 1f, true)
        assertEquals(0, s.gear, "manual starts in neutral and never shifts itself")
        repeat(4) { s.shift(t, up = true) }
        assertEquals(2, s.gear)
        assertEquals(2f, s.ratio(t))
        repeat(5) { s.shift(t, up = false) }
        assertEquals(-1, s.gear)
        assertEquals(1f, s.clutchFriction)
    }

    @Test
    fun effectiveDifferentials_PairDrivenWheels_AndShareTheTorque() {
        val v = VehicleComponent()
        assertEquals(listOf(2 to 3), v.effectiveDifferentials().map { it.leftWheel to it.rightWheel })
        assertEquals(1f, v.effectiveDifferentials().single().engineTorqueRatio)

        v.wheels.forEach { it.driven = true }
        v.wheels += WheelConfig(Vector3f(0f, 0f, -2f), driven = true)
        val awd = v.effectiveDifferentials()
        assertEquals(listOf(0 to 1, 2 to 3, 4 to -1), awd.map { it.leftWheel to it.rightWheel })
        assertEquals(1f, awd.sumOf { it.engineTorqueRatio.toDouble() }.toFloat(), 1e-6f)

        val custom = VehicleDifferential(0, 1, differentialRatio = 4f)
        v.differentials += custom
        assertEquals(listOf(custom), v.effectiveDifferentials())
    }
}
