package com.pafoid.skate.engine.physics3d.constraints

/**
 * Spring-style terms, so each backend derives its own gains: [frequency] in Hz, [damping] ratio (1 critical),
 * [maxTorque] in N·m.
 */
data class JointMotor(
    var frequency: Float = 20f,
    var damping: Float = 1f,
    var maxTorque: Float = Float.MAX_VALUE,
)
