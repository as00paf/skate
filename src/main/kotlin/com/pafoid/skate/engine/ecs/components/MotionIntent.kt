package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MountRequest
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/** Runtime only: nothing is saved, and the systems add it when it is missing. */
@Serializable
class MotionIntent : Component() {

    /** Set when written this frame; `CharacterMotionSystem` clears it after applying. */
    @Transient
    var pending: Boolean = false

    @Transient
    var state: String = ""

    /** World horizontal velocity (x/z) to set; ignored when [hasVelocity] is false. */
    @Transient
    val velocity: Vector3f = Vector3f()

    @Transient
    var hasVelocity: Boolean = false

    /** Desired heading in radians; NaN keeps the current one. */
    @Transient
    var targetYaw: Float = Float.NaN

    /** Smoothing rate in 1/s toward [targetYaw]; ignored when [snapYaw]. */
    @Transient
    var yawRate: Float = 0f

    @Transient
    var snapYaw: Boolean = false

    @Transient
    var impulse: Vector3f? = null

    @Transient
    var mount: MountRequest = MountRequest.NONE

    /** World vertical velocity to set, which replaces the ground following; NaN: none. */
    @Transient
    var verticalVelocity: Float = Float.NaN

    fun set(motion: CharacterMotion) {
        state = motion.state
        val v = motion.horizontalVelocity
        hasVelocity = v != null && !v.x.isNaN() && !v.z.isNaN()
        if (v != null && hasVelocity) velocity.set(v) else velocity.zero()
        targetYaw = motion.targetYaw
        yawRate = motion.yawRate
        snapYaw = motion.snapYaw
        impulse = motion.impulse?.let(::Vector3f)
        mount = motion.mount
        verticalVelocity = motion.verticalVelocity
        pending = true
    }

    override fun reset() {
        pending = false
        state = ""
        velocity.zero()
        hasVelocity = false
        targetYaw = Float.NaN
        yawRate = 0f
        snapYaw = false
        impulse = null
        mount = MountRequest.NONE
        verticalVelocity = Float.NaN
    }
}
