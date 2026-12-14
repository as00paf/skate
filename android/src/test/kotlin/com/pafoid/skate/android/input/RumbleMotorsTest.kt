package com.pafoid.skate.android.input

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RumbleMotorsTest {
    @Test
    fun amplitudes_twoMotors_strongFirstWeakSecond_extraMotorsOff() {
        assertArrayEquals(intArrayOf(255, 64, 0), RumbleMotors.amplitudes(3, 1f, 0.25f))
        assertArrayEquals(intArrayOf(0, 128), RumbleMotors.amplitudes(2, 0f, 0.5f))
    }

    @Test
    fun amplitudes_oneMotor_takesTheStronger_noMotorNothing() {
        assertArrayEquals(intArrayOf(204), RumbleMotors.amplitudes(1, 0.3f, 0.8f))
        assertArrayEquals(intArrayOf(), RumbleMotors.amplitudes(0, 1f, 1f))
    }

    @Test
    fun amplitude_anySpeedIsFelt_andOutOfRangeOrNaNIsClamped() {
        assertEquals(0, RumbleMotors.amplitude(0f))
        assertEquals(1, RumbleMotors.amplitude(0.0001f))
        assertEquals(255, RumbleMotors.amplitude(2f))
        assertEquals(0, RumbleMotors.amplitude(-1f))
        assertEquals(0, RumbleMotors.amplitude(Float.NaN))
    }
}
