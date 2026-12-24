package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.VehicleControls
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/**
 * Steers a sliding vehicle, once per fixed step: it holds the drift the driver asks for and catches every other slide.
 * The hand brake starts a drift by taking the rear tyres' sideways grip, which a locked wheel keeps in the solvers'
 * tyre model. The front wheels then follow the vehicle's motion, and leave it only as far as it takes to reach the
 * asked angle.
 */
internal class VehicleDrift {
    /** Which way the vehicle slides: 1 to its right (a left turn), -1 to its left, 0 while it does not. */
    private var side = 0f

    /** The hand brake was used in this slide, so throttle and steering may hold it. */
    private var asked = false

    /** Slide angle towards [side], in radians. */
    private var angle = 0f

    /** Smoothed rate at which [angle] grows, in rad/s. */
    private var widening = 0f

    /** Seconds the driver has steered against the drift. */
    private var countered = 0f

    /** Slide angle the driver asks for, in radians; 0 straightens the vehicle. */
    private var target = 0f

    /** Share of the rear tyres' sideways grip left. */
    var rearGrip = 1f
        private set

    val active: Boolean get() = side != 0f

    fun reset() {
        side = 0f
        rearGrip = 1f
    }

    fun update(input: VehicleControls, motion: VehicleMotion, config: VehicleDriveConfig, dt: Float) {
        if (motion.airborne || motion.forwardSpeed < MIN_SPEED || motion.maxSteerAngle <= 0f) {
            reset()
            return
        }
        if (!active) start(input, motion, config)
        val now = side * motion.slideAngle
        widening += ((now - angle) / dt - widening) * dt / (RATE_SMOOTHING + dt)
        angle = now
        if (input.handBrake > 0f) {
            asked = config.driftGrip < 1f
        } else if (angle < END_ANGLE) {
            side = 0f
        }
        target = if (active) askedAngle(input, motion, config, dt) else 0f
        updateGrip(input, config, dt)
    }

    /** Steering, as a share of the largest angle, that brings the slide to the asked angle; only while [active]. */
    fun steering(motion: VehicleMotion): Float {
        val frontSlip = (target - angle) * ANGLE_GAIN - widening * RATE_GAIN
        val wheels = angle - frontSlip.coerceIn(-MAX_FRONT_SLIP, MAX_FRONT_SLIP)
        return (side * wheels / motion.maxSteerAngle).coerceIn(-1f, 1f)
    }

    private fun start(input: VehicleControls, motion: VehicleMotion, config: VehicleDriveConfig) {
        val caught = max(END_ANGLE, Math.toRadians(config.driftHelpAngle.toDouble()).toFloat())
        side = when {
            abs(motion.slideAngle) > caught -> sign(motion.slideAngle)
            input.handBrake > 0f -> -sign(input.steering)
            else -> 0f
        }
        asked = false
        angle = side * motion.slideAngle
        widening = 0f
        countered = 0f
    }

    private fun askedAngle(
        input: VehicleControls,
        motion: VehicleMotion,
        config: VehicleDriveConfig,
        dt: Float,
    ): Float {
        if (side * input.steering > 0f) countered += dt
        if (!asked || input.throttle <= 0f && input.handBrake <= 0f) return 0f
        val full = Math.toRadians(config.driftAngle.toDouble()).toFloat() - COUNTER_RATE * countered
        return abs(input.steering) * full.coerceIn(0f, motion.maxSteerAngle + PAST_LOCK)
    }

    private fun updateGrip(input: VehicleControls, config: VehicleDriveConfig, dt: Float) {
        val sliding = active && asked
        val loss = if (sliding) 1f - ((angle - target) / GRIP_RANGE).coerceIn(0f, 1f) else input.handBrake
        val locked = minOf(LOCKED_GRIP, config.driftGrip)
        val lowest = if (config.driftGrip < 1f) config.driftGrip + (locked - config.driftGrip) * input.handBrake else 1f
        val grip = 1f + (lowest - 1f) * loss
        rearGrip = minOf(grip, rearGrip + dt / GRIP_RETURN)
    }

    private companion object {
        /** Below this forward speed the hand brake only stops the vehicle, in m/s. */
        const val MIN_SPEED = 5f

        /** Slide angle under which the vehicle drives straight again, in radians. */
        const val END_ANGLE = 0.07f

        /** How fast steering against the drift narrows it, in rad/s. */
        const val COUNTER_RATE = 0.05f

        /** A drift wider than the front wheels turn plus this cannot be caught, in radians. */
        const val PAST_LOCK = 0.04f

        /** Slide past the asked angle over which the rear tyres get all their grip back, in radians. */
        const val GRIP_RANGE = 0.2f

        /** Seconds the rear tyres take to get their full grip back. */
        const val GRIP_RETURN = 0.25f

        /** Sideways grip under full hand brake: low enough to start the slide at hairpin speed. */
        const val LOCKED_GRIP = 0.24f

        /** Largest angle between the front wheels and their motion, in radians: past where tyres grip best. */
        const val MAX_FRONT_SLIP = 0.12f

        /** Front slip for each radian of missing slide angle, and for each rad/s at which the slide grows. */
        const val ANGLE_GAIN = 1.8f
        const val RATE_GAIN = 0.45f
        const val RATE_SMOOTHING = 0.03f
    }
}
