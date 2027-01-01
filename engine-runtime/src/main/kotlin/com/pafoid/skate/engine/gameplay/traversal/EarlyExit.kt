package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f

/** From when a climb may be left: both feet and the body are on the top, though the clip still stands up. */
internal object EarlyExit {
    /** Metres the body stands past the edge. */
    private const val PAST_EDGE = 0.05f

    /** Metres under the top. */
    private const val SUNK = 0.05f

    /**
     * Seconds; the end of [body] when it is only there then. The body ends [inset] past the edge, on the top.
     * [feetUp] is how high the lower foot is over the top, by the time on [body].
     */
    fun from(body: List<WarpPoint>, inset: Float, feetUp: (Float) -> Float): Float {
        val stand = body.last().position
        val start = body.first().position
        val into = Vector3f(stand).sub(start).setComponent(1, 0f)
        if (into.lengthSquared() < 1e-8f) return body.last().time
        into.normalize()
        val there = body.takeLastWhile { p ->
            val left = Vector3f(stand).sub(p.position).dot(into)
            left <= inset - PAST_EDGE && p.position.y >= stand.y - SUNK && feetUp(p.time) >= -SUNK
        }
        return there.firstOrNull()?.time ?: body.last().time
    }
}

/** The stick is pushed, not back to the edge, and the feet are on the top since [from]. */
internal fun leavesEarly(c: TraversalComponent, input: TraversalInput, from: Float): Boolean =
    c.time >= from && input.move.length() >= c.ledgeTuning.stickThreshold && input.move.dot(input.forward) >= 0f

/** Runs on from where the move put him last, at the speed it had there. */
internal fun TraversalStep.leave(
    c: TraversalComponent, body: TraversalBody, path: List<WarpPoint>, exit: Vector3f,
): TraversalEvent {
    val at = Vector3f(c.placedFeet ?: body.feet)
    val slope = MotionWarp.sample(path, c.time).position.sub(MotionWarp.sample(path, c.time - SLOPE_SECONDS).position)
        .div(SLOPE_SECONDS).setComponent(1, 0f)
    at.y = path.last().position.y
    return finish(c, body, at, if (slope.length() > exit.length()) slope else Vector3f(exit))
}

private const val SLOPE_SECONDS = 0.05f
