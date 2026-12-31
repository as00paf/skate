package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.floor

/** How the clip of a move follows the body: the body moves the character, the clip only poses him. */
object TraversalPose {
    private val PATH = RootAxes(up = true, forward = true)
    private val CLIMB = RootAxes(up = true)
    private val SIDE = RootAxes(side = true)
    private val ALL = RootAxes(side = true, up = true, forward = true)

    /**
     * What the body does itself, so the clip must not do it again. Over a box and onto a ledge the pose keeps to the
     * clip's path, wherever the body is; under a bar it hangs from the clip's own hands. [footOffset]: the object's
     * origin over the feet.
     */
    fun bodyMoves(c: TraversalComponent, clip: MoveClip, footOffset: Float = 0f): RootAxes {
        val plan = c.plan
        val vault = plan?.hips
        val climb = climbingHips(c)
        return when {
            c.state == TraversalState.VAULT && plan != null && vault != null ->
                along(vault, c.time, footOffset + landingCrouch(plan, c, clip))
            climb != null -> along(climb, c.time, footOffset)
            c.state == TraversalState.POLE -> ALL.copy(lean = c.climbHold?.pole?.lean ?: 0f)
            c.state == TraversalState.BARS -> RootAxes(place = underBar(c, clip))
            c.state == TraversalState.SWING -> {
                val lean = -(c.barHold?.angle ?: 0f)
                val place = underBar(c, clip, lean)
                if (place == null) ALL.copy(lean = lean) else SIDE.copy(lean = lean, place = place)
            }
            else -> bodyMoves(c.state)
        }
    }

    /** Swinging about the hands, not about the hips: a shoulder that swings away takes the hand off the bar. */
    private fun underBar(c: TraversalComponent, clip: MoveClip, lean: Float = 0f): Vector3f? {
        val bar = c.barHold
        val hands = clip.hands
        if (bar == null || hands == null) return null
        val reach = c.overheadTuning.handReach
        val at = hands.middle(clipTime(c, clip).takeUnless { it.isNaN() } ?: 0f)
        val off = Vector3f(0f, reach - at.y, -at.z).rotateX(lean).rotateY(bar.yaw)
        return bar.feet(reach).add(off)
    }

    private fun along(hips: List<WarpPoint>, time: Float, up: Float) =
        PATH.copy(place = MotionWarp.sample(hips, time).position.add(0f, up, 0f))

    /** The hips' height at the end of a vault's clip, eased in on the way down. */
    private fun landingCrouch(plan: VaultPlan, c: TraversalComponent, clip: MoveClip): Float {
        val part = clip.part(TraversalState.VAULT)
        val height = clip.at(part.endInclusive).y - clip.at(part.start).y
        return height * MotionWarp.progress(plan.plantTime, plan.duration, c.time)
    }

    private fun bodyMoves(state: TraversalState): RootAxes = when (state) {
        TraversalState.VAULT, TraversalState.GRAB, TraversalState.CLIMB_UP, TraversalState.DROP,
        TraversalState.STEP_UP, TraversalState.WALL_RUN, TraversalState.WALL_CLIMB,
        -> PATH
        TraversalState.LADDER -> CLIMB
        TraversalState.SHIMMY -> SIDE
        else -> RootAxes.NONE
    }

    /** Whether the move repeats [clip] for as long as it lasts. */
    fun loops(state: TraversalState): Boolean =
        state in LOOPS

    /** Seconds into [clip] for the current move; NaN lets the clip play on by itself. */
    fun clipTime(c: TraversalComponent, clip: MoveClip): Float {
        if (clip.duration <= 0f) return Float.NaN
        return when (c.state) {
            TraversalState.STEP_UP, TraversalState.WALL_RUN, TraversalState.DROP -> held(c.time, clip)
            TraversalState.VAULT -> c.plan?.let { along(c.time / it.duration, clip, clip.part(c.state)) } ?: Float.NaN
            TraversalState.GRAB, TraversalState.CLIMB_UP ->
                c.path?.let { along(c.time / it.duration, clip, it.part ?: clip.part(c.state)) } ?: Float.NaN
            TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE, TraversalState.BARS,
            TraversalState.SWING,
            -> wrapped(c.time, clip)
            TraversalState.SHIMMY -> shimmyTime(c, clip)
            TraversalState.WALL_RUN_SIDE -> sideRunTime(c, clip)
            else -> Float.NaN
        }
    }

    /** [share] of the move, through the [part] of the clip that shows it. */
    private fun along(share: Float, clip: MoveClip, part: ClosedFloatingPointRange<Float>): Float =
        held(part.start + share * (part.endInclusive - part.start), clip)

    private val LOOPS =
        setOf(TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE, TraversalState.SHIMMY)
}

private const val END_MARGIN = 1e-3f

/** Metres. */
private const val MIN_CYCLE = 0.05f

/** A clip asked for its very end starts over. */
private fun held(time: Float, clip: MoveClip) = time.coerceIn(0f, (clip.duration - END_MARGIN).coerceAtLeast(0f))

private fun wrapped(time: Float, clip: MoveClip) = time - floor(time / clip.duration) * clip.duration

private fun shimmyTime(c: TraversalComponent, clip: MoveClip): Float {
    val cycle = abs(clip.sideTravel)
    return if (cycle < MIN_CYCLE) Float.NaN else wrapped(c.time / cycle * clip.duration, clip)
}

/** Slower than the clip when the run may last longer, so the clip never starts over on the wall. */
private fun sideRunTime(c: TraversalComponent, clip: MoveClip): Float {
    val longest = c.sideRun?.tuning?.maxTime ?: return Float.NaN
    return held(c.time * clip.duration / longest.coerceAtLeast(clip.duration), clip)
}

private fun climbingHips(c: TraversalComponent): List<WarpPoint>? = when (c.state) {
    TraversalState.CLIMB_UP -> c.path?.hips
    TraversalState.WALL_RUN -> c.move?.hips
    else -> null
}
