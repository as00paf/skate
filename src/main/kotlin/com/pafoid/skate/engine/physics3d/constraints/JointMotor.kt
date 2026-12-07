package com.pafoid.skate.engine.physics3d.constraints

/**
 * A pose motor on a joint (PHY-19 §3.1): spring-style terms, so each backend derives its own gains from the same
 * numbers. [frequency] in Hz (stiffness), [damping] as a ratio (1 = critically damped), [maxTorque] in N·m.
 * Targets are set per step with `IPhysics3D.setJointMotorTarget`.
 */
data class JointMotor(
    var frequency: Float = 20f,
    var damping: Float = 1f,
    var maxTorque: Float = Float.MAX_VALUE,
)
