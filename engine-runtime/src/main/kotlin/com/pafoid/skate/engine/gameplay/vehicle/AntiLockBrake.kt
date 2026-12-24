package com.pafoid.skate.engine.gameplay.vehicle

/** What one wheel does at the start of a step, as [AntiLockBrake] needs it. */
class WheelMotion {
    /** Speed the wheel turns at, in rad/s, forwards or backwards. */
    var spin = 0f

    /** [spin] of a wheel that rolls without slip at the ground's speed. */
    var rollingSpin = 0f

    /** Brake input that takes 1 rad/s from the wheel in one step; 0 when its brake is not to be eased. */
    var brakePerSpin = 0f
}

/**
 * Holds one braked wheel at a slip ratio. How much the wheel slowed in the last step tells which part of the brake the
 * tyre did not carry; the next brake is the part it did carry, and what brings the wheel to the wanted speed.
 */
internal class AntiLockBrake {
    private var braking = false
    private var applied = 0f
    private var previousSpin = 0f

    /** [input] eased for [wheel] to turn [slip] slower than it rolls; [strength] 0 passes the input on. */
    fun update(input: Float, wheel: WheelMotion, slip: Float, strength: Float): Float {
        if (wheel.brakePerSpin <= 0f) {
            reset()
            return input
        }
        val carried = if (braking) applied - (previousSpin - wheel.spin) * wheel.brakePerSpin else input
        val wanted = carried + (wheel.spin - wheel.rollingSpin * (1f - slip)) * wheel.brakePerSpin
        val stopping = STOP_MARGIN * wheel.spin * wheel.brakePerSpin
        val eased = minOf(wanted, stopping, input).coerceAtLeast(0f)
        applied = input + (eased - input) * strength.coerceIn(0f, 1f)
        previousSpin = wheel.spin
        braking = true
        return applied
    }

    fun reset() {
        braking = false
    }

    private companion object {
        /** Part of the brake that stops the wheel in one step which may be used: a stopped wheel has locked. */
        const val STOP_MARGIN = 0.95f
    }
}
