package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.VehicleControls
import kotlin.math.abs
import kotlin.math.max

/** What the vehicle does at the start of a step, as [VehicleDriveModel] needs it. */
class VehicleMotion {
    /** Speed along the chassis, in m/s; negative backwards. */
    var forwardSpeed = 0f

    /** Angle from the heading to the motion, in radians, positive when the vehicle slides to its right. */
    var slideAngle = 0f

    /** Highest slip ratio by which a driven wheel on the ground spins too fast. */
    var spinSlip = 0f

    /** In the vehicle's wheel order. */
    var wheels = emptyList<WheelMotion>()
        private set
    var airborne = false

    /** `VehicleComponent.maxSteerAngle`, in radians. */
    var maxSteerAngle = 0f

    /** Takes [count] wheels, none of whose brakes is to be eased. */
    fun resetWheels(count: Int) {
        if (wheels.size != count) wheels = List(count) { WheelMotion() }
        wheels.forEach { it.brakePerSpin = 0f }
    }
}

/**
 * Turns the driver's inputs into what the wheels get, once per fixed step: steering rate and speed curve, drifts,
 * traction control and anti-lock brakes. It keeps the state between steps, so one vehicle needs one model.
 */
class VehicleDriveModel {
    private var steerInput = 0f
    private val traction = SlipLimiter()
    private var antiLock = emptyList<AntiLockBrake>()
    private val drift = VehicleDrift()

    /** [input] with the assists of [config] applied, into [out]. */
    fun update(
        input: VehicleControls,
        motion: VehicleMotion,
        config: VehicleDriveConfig,
        dt: Float,
        out: VehicleControls,
    ) {
        drift.update(input, motion, config, dt)
        out.rearGrip = drift.rearGrip
        val steering = steering(input.steering.coerceIn(-1f, 1f), motion, config, dt)
        val help = if (drift.active) config.driftHelp.coerceIn(0f, 1f) else 0f
        out.steering = steering + (drift.steering(motion) - steering) * help
        out.throttle = throttle(input.throttle.coerceIn(-1f, 1f), motion, config, dt)
        out.brake = input.brake.coerceIn(0f, 1f)
        easeBrakes(motion, config, out)
        out.handBrake = input.handBrake.coerceIn(0f, 1f)
    }

    fun reset() {
        steerInput = 0f
        traction.reset()
        antiLock.forEach { it.reset() }
        drift.reset()
    }

    private fun steering(input: Float, motion: VehicleMotion, config: VehicleDriveConfig, dt: Float): Float {
        val returning = abs(input) < abs(steerInput) || input * steerInput < 0f
        val rate = if (returning) config.steerReturnRate else config.steerRate
        steerInput = if (rate <= 0f) input else approach(steerInput, input, rate * dt)
        val share = if (config.steerSpeedCurve.isEmpty()) {
            1f
        } else {
            LinearCurves.value(config.steerSpeedCurve, abs(motion.forwardSpeed)).coerceIn(0f, 1f)
        }
        return (steerInput * share).coerceIn(-1f, 1f)
    }

    private fun throttle(input: Float, motion: VehicleMotion, config: VehicleDriveConfig, dt: Float): Float {
        if (input == 0f) {
            traction.reset()
            return 0f
        }
        val limit = if (motion.airborne) traction.scale else traction.update(motion.spinSlip, config.tractionSlip, dt)
        return input * blend(limit, config.tractionControl)
    }

    /** Each wheel's brake on its own, so the wheels with less load or grip do not take the others' brakes away. */
    private fun easeBrakes(motion: VehicleMotion, config: VehicleDriveConfig, out: VehicleControls) {
        val count = motion.wheels.size
        if (antiLock.size != count) antiLock = List(count) { AntiLockBrake() }
        if (out.brakeShares.size != count) out.brakeShares = FloatArray(count)
        out.brakeShares.fill(1f)
        if (out.brake == 0f || abs(motion.forwardSpeed) < MIN_ANTI_LOCK_SPEED) {
            antiLock.forEach { it.reset() }
            return
        }
        for (i in 0 until count) {
            val eased = antiLock[i].update(out.brake, motion.wheels[i], config.antiLockSlip, config.antiLock)
            out.brakeShares[i] = eased / out.brake
        }
    }

    private fun blend(limit: Float, strength: Float) = 1f + (limit - 1f) * strength.coerceIn(0f, 1f)

    private fun approach(from: Float, to: Float, step: Float) = from + (to - from).coerceIn(-step, step)

    private companion object {
        /** Below this speed the brakes may lock, so the vehicle stops and holds, in m/s. */
        const val MIN_ANTI_LOCK_SPEED = 2f
    }
}

/**
 * Scales a pedal so a wheel's slip stays under a target: it cuts fast, comes back fast to just under where the wheel
 * let go, and feels its way up from there. It reads the slip smoothed over a few steps: the solvers' wheel speed swings
 * from step to step on high grip, and following each swing would pump the pedal.
 */
internal class SlipLimiter {
    /** Slip over the target, smoothed. */
    private var smoothed = 0f
    private var cutting = false

    /** The [scale] that held before the last cut, less a margin. */
    private var held = 1f

    /** Share of the pedal to pass on, [MIN_SCALE] to 1. */
    var scale = 1f
        private set

    fun update(slip: Float, target: Float, dt: Float): Float {
        val relative = (slip / max(target, MIN_TARGET)).coerceIn(0f, MAX_RELATIVE_SLIP)
        smoothed += (relative - smoothed) * dt / (SMOOTHING + dt)
        val error = smoothed - 1f
        if (error > 0f && !cutting) held = max(scale, held * HOLD_DROP) * HOLD_MARGIN
        cutting = error > 0f
        val rate = when {
            cutting -> CUT_RATE
            scale < held -> RETURN_RATE
            else -> PROBE_RATE
        }
        scale = (scale - error * rate * dt).coerceIn(MIN_SCALE, 1f)
        return scale
    }

    fun reset() {
        smoothed = 0f
        cutting = false
        held = 1f
        scale = 1f
    }

    private companion object {
        /** Time constant of the slip filter, in seconds: about three steps at 60 Hz. */
        const val SMOOTHING = 0.05f
        const val MIN_TARGET = 0.01f

        /** Slip over the target counts up to this many targets, so one spike does not close the pedal. */
        const val MAX_RELATIVE_SLIP = 2.5f
        const val HOLD_MARGIN = 0.9f

        /** Lowest part of the held level one cut may leave: a second cut in one slide starts from a low pedal. */
        const val HOLD_DROP = 0.8f

        /** Pedal share lost per second, for each target's worth of slip over the target. */
        const val CUT_RATE = 6f

        /** Pedal share given back per second at no slip, under and over the held level. */
        const val RETURN_RATE = 8f
        const val PROBE_RATE = 0.6f
        const val MIN_SCALE = 0.05f
    }
}
