package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleControls
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Runs a vehicle's [VehicleDriveModel] on its chassis before the solver reads the controls. */
class VehicleAssists {
    private val input = VehicleControls()
    private val motion = VehicleMotion()
    private val rotation = Quaternionf()
    private val velocity = Vector3f()
    private val spin = Vector3f()
    private val point = Vector3f()

    /** Sets [VehicleComponent.assisted] from the inputs; without an enabled [drive] the inputs pass as they are. */
    fun apply(vehicle: VehicleComponent, drive: VehicleDriveComponent?, body: RigidBody3D, dt: Float) {
        val handle = body.rawBody?.takeIf { dt > 0f }
        if (drive == null || !drive.enabled || handle == null) {
            drive?.model?.reset()
            vehicle.assisted = null
            return
        }
        read(vehicle, handle, dt)
        val out = vehicle.assisted ?: VehicleControls().also { vehicle.assisted = it }
        drive.model.update(input.set(vehicle), motion, drive.config, dt, out)
        if (motion.airborne) steerInAir(body, handle, drive.config.airControl, dt)
    }

    /** Fills [motion] from the chassis and the wheel states of the last step. */
    private fun read(vehicle: VehicleComponent, handle: IRigidBodyHandle, dt: Float) {
        handle.getRotation(rotation)
        rotation.transformInverse(velocity.set(handle.linearVelocity))
        rotation.transformInverse(spin.set(handle.angularVelocity))
        motion.forwardSpeed = velocity.z
        motion.slideAngle = atan2(-velocity.x, abs(velocity.z))
        motion.maxSteerAngle = vehicle.maxSteerAngle
        motion.spinSlip = 0f
        motion.lockSlip = 0f
        motion.lockFreeBrake = 1f
        val states = vehicle.wheelStates
        motion.airborne = states.isNotEmpty() && states.none { it.grounded }
        val driven = vehicle.effectiveDifferentials()
        for ((i, wheel) in vehicle.wheels.withIndex()) {
            val state = states.getOrNull(i)?.takeIf { it.grounded && holdsAtRest(wheel) } ?: continue
            val ground = groundSpeed(wheel, state, handle)
            val rolling = abs(state.angularVelocity) * wheel.radius
            readBraking(wheel, rolling, ground, dt)
            driven.firstOrNull { it.leftWheel == i || it.rightWheel == i }?.let {
                readTraction(rolling, max(ground, idleSpeed(vehicle, it) * wheel.radius))
            }
        }
    }

    private fun readTraction(rolling: Float, unspun: Float) {
        motion.spinSlip = max(motion.spinSlip, (rolling - unspun) / max(unspun, MIN_SLIP_SPEED))
    }

    /**
     * Whether the wheel's slip can be controlled: a tyre whose curve gives little grip at zero slip (Jolt's default)
     * slips every other step however gently it is driven, so holding its slip down would take its grip away.
     */
    private fun holdsAtRest(wheel: WheelConfig): Boolean =
        !wheel.runner && LinearCurves.value(wheel.longitudinalFriction, 0f) >= MIN_ROLLING_GRIP

    /** Speed of the ground under a wheel, along the wheel. */
    private fun groundSpeed(wheel: WheelConfig, state: WheelState, handle: IRigidBodyHandle): Float {
        point.set(wheel.offset).sub(handle.centerOfMass)
        val along = spin.cross(point, point).add(velocity)
        return abs(along.z * cos(state.steerAngle) - along.x * sin(state.steerAngle))
    }

    private fun readBraking(wheel: WheelConfig, rolling: Float, ground: Float, dt: Float) {
        motion.lockSlip = max(motion.lockSlip, (ground - rolling) / max(ground, MIN_SLIP_SPEED))
        if (wheel.maxBrakeTorque > 0f) {
            val stopTorque = rolling / wheel.radius * wheel.inertia / dt
            motion.lockFreeBrake = minOf(motion.lockFreeBrake, STOP_MARGIN * stopTorque / wheel.maxBrakeTorque)
        }
    }

    /** Spin in rad/s the idling engine gives a wheel in the current gear: no throttle turns it slower. */
    private fun idleSpeed(vehicle: VehicleComponent, differential: VehicleDifferential): Float {
        val transmission = vehicle.transmission
        val gear = vehicle.currentGear
        val ratios = if (gear > 0) transmission.gearRatios else transmission.reverseGearRatios
        val ratio = ratios.getOrNull(abs(gear) - 1)
        val turns = abs((ratio ?: return 0f) * differential.differentialRatio)
        return if (turns > 0f) vehicle.engine.minRpm / RPM_PER_RADIAN / turns else 0f
    }

    /** Levels pitch and roll, and turns the vehicle with the steering input. */
    private fun steerInAir(body: RigidBody3D, handle: IRigidBodyHandle, control: Float, dt: Float) {
        val strength = control.coerceIn(0f, 1f)
        if (strength == 0f) return
        val lean = rotation.transform(point.set(0f, 1f, 0f)).cross(UP)
        val current = velocity.set(handle.angularVelocity)
        val target = lean.mul(LEVEL_RATE)
        target.y = -input.steering.coerceIn(-1f, 1f) * AIR_TURN_RATE
        if (input.steering == 0f) target.y = current.y
        body.angularVelocity = Vector3f(current).lerp(target, strength * dt / (AIR_RESPONSE + dt))
    }

    private companion object {
        /** Revolutions per minute in one rad/s. */
        const val RPM_PER_RADIAN = 9.549297f

        val UP = Vector3f(0f, 1f, 0f)

        /** Grip at zero slip from which traction control and anti-lock brakes work. */
        const val MIN_ROLLING_GRIP = 0.5f

        /** Slip is measured against at least this ground speed, in m/s: a ratio means nothing at a standstill. */
        const val MIN_SLIP_SPEED = 3f

        /** Part of the torque that stops a wheel in one step the anti-lock brakes may use. */
        const val STOP_MARGIN = 0.95f

        /** Turning speed towards level for a vehicle on its side, in rad/s. */
        const val LEVEL_RATE = 2f

        /** Turning speed at full steering, in rad/s. */
        const val AIR_TURN_RATE = 1.2f

        /** Time constant of the air control at full strength, in seconds. */
        const val AIR_RESPONSE = 0.25f
    }
}
