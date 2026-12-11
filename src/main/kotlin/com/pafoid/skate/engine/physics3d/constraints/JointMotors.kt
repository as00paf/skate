package com.pafoid.skate.engine.physics3d.constraints

import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI

/** Backend-neutral maths for [JointMotor]s: spring gains and per-axis servo angles. */
object JointMotors {
    private const val TWO_PI = (2.0 * PI).toFloat()

    /** Largest motor torque handed to a backend: `Float.MAX_VALUE` times a step would overflow. */
    const val TORQUE_CAP = 1e6f

    /** Spring stiffness k = I·(2πf)² for a joint whose effective inertia is [inertia]. */
    fun stiffness(inertia: Float, motor: JointMotor): Float {
        val w = TWO_PI * motor.frequency
        return inertia * w * w
    }

    /** Spring damping c = 2ζ·I·2πf. */
    fun damping(inertia: Float, motor: JointMotor): Float = 2f * motor.damping * inertia * TWO_PI * motor.frequency

    fun torque(motor: JointMotor): Float = motor.maxTorque.coerceIn(0f, TORQUE_CAP)

    /**
     * Euler order Rx·Ry·Rz, as a `RotationOrder.XYZ` 6-DOF joint; Y stays within ±π/2, which ragdoll swings stay well
     * inside.
     */
    fun servoAngles(target: Quaternionf, out: Vector3f = Vector3f()): Vector3f = Quaternionf(target).normalize().getEulerAnglesXYZ(out)
}
