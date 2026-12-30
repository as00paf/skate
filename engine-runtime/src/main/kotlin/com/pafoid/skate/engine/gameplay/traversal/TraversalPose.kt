package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import kotlin.math.abs
import kotlin.math.floor

/** How the clip of a move follows the body: the body moves the character, the clip only poses him. */
object TraversalPose {
    private val PATH = RootAxes(up = true, forward = true)
    private val CLIMB = RootAxes(up = true)
    private val SIDE = RootAxes(side = true)
    private val ALL = RootAxes(side = true, up = true, forward = true)

    /** What the body does itself in [state], so the clip must not do it again. */
    fun bodyMoves(state: TraversalState): RootAxes = when (state) {
        TraversalState.VAULT, TraversalState.GRAB, TraversalState.CLIMB_UP, TraversalState.DROP,
        TraversalState.STEP_UP, TraversalState.WALL_RUN,
        -> PATH
        TraversalState.WALL_CLIMB, TraversalState.LADDER -> CLIMB
        TraversalState.SHIMMY -> SIDE
        TraversalState.SWING -> ALL
        else -> RootAxes.NONE
    }

    /** Whether the move repeats [clip] for as long as it lasts. */
    fun loops(state: TraversalState): Boolean =
        state == TraversalState.WALL_CLIMB || state == TraversalState.LADDER || state == TraversalState.SHIMMY

    /** Seconds into [clip] for the current move; NaN lets the clip play on by itself. */
    fun clipTime(c: TraversalComponent, clip: MoveClip): Float {
        if (clip.duration <= 0f) return Float.NaN
        return when (c.state) {
            TraversalState.STEP_UP, TraversalState.WALL_RUN, TraversalState.DROP -> held(c.time, clip)
            TraversalState.CLIMB_UP -> c.path?.let { held(c.time / it.duration * clip.duration, clip) } ?: Float.NaN
            TraversalState.WALL_CLIMB, TraversalState.LADDER -> wrapped(c.time, clip)
            TraversalState.SHIMMY -> {
                val cycle = abs(clip.sideTravel)
                if (cycle < MIN_CYCLE) Float.NaN else wrapped(c.time / cycle * clip.duration, clip)
            }
            else -> Float.NaN
        }
    }

    /** A clip asked for its very end starts over. */
    private fun held(time: Float, clip: MoveClip) = time.coerceIn(0f, (clip.duration - END_MARGIN).coerceAtLeast(0f))

    private fun wrapped(time: Float, clip: MoveClip) = time - floor(time / clip.duration) * clip.duration

    private const val END_MARGIN = 1e-3f

    /** Metres. */
    private const val MIN_CYCLE = 0.05f
}
