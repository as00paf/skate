package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** Times in seconds. The body leaves the ground at once: this only sets how the jump looks. */
@Serializable
data class PushOffTuning(
    /** Where in the TAKEOFF clip the feet push off. What comes before it plays only during a wind-up. */
    @field:Range(min = 0.0) var clipStart: Float = 0.72f,
    /** The push-off shows for this long before the falling pose. */
    @field:Range(min = 0.0) var time: Float = 0.35f,
    @field:Range(min = 0.0) var blend: Float = 0.15f,
)

/** The pose of a jump from the press until he falls. */
object PushOff {
    /** Optional clips for a jump out of a run, which start as a foot pushes off. Without them TAKEOFF plays. */
    const val RUN_LEFT_KNEE = "TAKEOFF_RUN_LEFT"
    const val RUN_RIGHT_KNEE = "TAKEOFF_RUN_RIGHT"

    /** A foot in the air swings forward, so its height counts for more than how far behind it is. */
    private const val SWING = 1.5f

    fun leftKneeLeads(leftFoot: Vector3f, rightFoot: Vector3f): Boolean =
        leftFoot.z - rightFoot.z + SWING * (leftFoot.y - rightFoot.y) >= 0f

    private fun poseOf(c: LocomotionComponent, input: CharacterInput): String {
        val runs = c.speed > (c.walkSpeed + c.runSpeed) * c.speedScale / 2f
        val knee = if (input.leftKneeLeads) RUN_LEFT_KNEE else RUN_RIGHT_KNEE
        return knee.takeIf { runs && it in c.animations } ?: LocomotionState.TAKEOFF.name
    }

    internal fun advance(
        c: LocomotionComponent, input: CharacterInput, changed: Boolean, current: LocomotionState, dt: Float,
    ) {
        val rises = current == LocomotionState.TAKEOFF || current == LocomotionState.AIR
        if (changed && current == LocomotionState.TAKEOFF) {
            c.pushOffTime = -c.takeOffTime
            c.pushOffPose = poseOf(c, input)
        } else if (!rises || c.pushOffTime + dt > c.pushOffTuning.time) {
            c.pushOffTime = Float.NaN
        } else {
            c.pushOffTime += dt
        }
    }

    internal fun shown(c: LocomotionComponent, motion: CharacterMotion): CharacterMotion {
        if (c.pushOffTime.isNaN()) return motion
        val ofTheRun = c.pushOffPose != LocomotionState.TAKEOFF.name
        val start = if (ofTheRun) 0f else c.pushOffTuning.clipStart
        return motion.copy(
            state = c.pushOffPose,
            animation = c.animations[c.pushOffPose],
            animationRate = 1f,
            animationTime = (start + c.pushOffTime).coerceAtLeast(0f),
            bodyMoves = if (ofTheRun) RootAxes.NONE else RootAxes(up = true),
            blendTime = c.pushOffTuning.blend,
        )
    }
}
