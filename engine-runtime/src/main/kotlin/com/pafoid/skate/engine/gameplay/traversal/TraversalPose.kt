package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.floor

/** How the clip of a move follows the body: the body moves the character, the clip only poses him. */
object TraversalPose {
    private val PATH = RootAxes(up = true, forward = true)
    private val CLIMB = RootAxes(up = true)
    private val SIDE = RootAxes(side = true)
    private val FLIES = setOf(TraversalState.JUMP_BACK, TraversalState.HOP)
    private val ALL = RootAxes(side = true, up = true, forward = true)

    /**
     * What the body does itself, so the clip must not do it again. Over a box and onto a ledge the pose keeps to the
     * clip's path, wherever the body is; under a bar it hangs from the clip's own hands. The body is drawn where it was
     * [behind] seconds ago: a frame until physics sees it, and a step until it is shown.
     */
    fun bodyMoves(c: TraversalComponent, clip: MoveClip, behind: Float = 0f): RootAxes {
        val vault = c.plan?.pose?.hips
        val climb = climbingHips(c, behind)
        return when {
            c.state == TraversalState.VAULT && vault != null ->
                PATH.copy(off = MotionWarp.sample(vault, c.time - behind).position)
            climb != null -> PATH.copy(off = climb)
            c.state in FLIES -> ALL.copy(off = flying(c, behind))
            c.state == TraversalState.POLE -> ALL.copy(lean = c.climbHold?.pole?.lean ?: 0f)
            c.state == TraversalState.BARS -> RootAxes(off = underBar(c, clip))
            c.state == TraversalState.SWING -> {
                val lean = c.barHold?.let { it.rate * behind - it.angle } ?: 0f
                val off = underBar(c, clip, lean)
                if (off == null) ALL.copy(lean = lean) else SIDE.copy(lean = lean, off = off)
            }
            else -> ownMoves(c).copy(lean = c.climbHold?.lean ?: 0f)
        }
    }

    private fun flying(c: TraversalComponent, behind: Float): Vector3f? =
        if (c.state == TraversalState.HOP) c.hopping?.hipsOff(c.time, behind) else c.jump?.hipsOff(c.time, behind)

    /** Swinging about the hands, not about the hips: a shoulder that swings away takes the hand off the bar. */
    private fun underBar(c: TraversalComponent, clip: MoveClip, lean: Float = 0f): Vector3f? {
        val bar = c.barHold
        val hands = clip.hands
        if (bar == null || hands == null) return null
        val reach = c.overheadTuning.handReach
        val at = hands.middle(clipTime(c, clip).takeUnless { it.isNaN() } ?: 0f)
        return Vector3f(0f, reach - at.y, -at.z).rotateX(lean).rotateY(bar.yaw)
    }

    private fun ownMoves(c: TraversalComponent): RootAxes = when (c.state) {
        TraversalState.VAULT, TraversalState.GRAB, TraversalState.CLIMB_UP, TraversalState.DROP,
        TraversalState.STEP_UP, TraversalState.WALL_RUN,
        -> PATH
        TraversalState.WALL_CLIMB -> if (c.climbsAside) SIDE else PATH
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
            TraversalState.STEP_UP, TraversalState.WALL_RUN, TraversalState.DROP, TraversalState.GET_DOWN ->
                moveTime(c, clip)
            TraversalState.JUMP_BACK -> jumpBackTime(c, clip)
            TraversalState.VAULT -> vaultTime(c, clip)
            TraversalState.GRAB, TraversalState.CLIMB_UP, TraversalState.HOP -> pathTime(c, clip)
            TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE, TraversalState.BARS,
            TraversalState.SWING,
            -> wrapped(c.time, clip)
            TraversalState.SHIMMY -> shimmyTime(c, clip)
            TraversalState.WALL_RUN_SIDE -> sideRunTime(c, clip)
            else -> Float.NaN
        }
    }

    private fun vaultTime(c: TraversalComponent, clip: MoveClip): Float {
        val plan = c.plan ?: return Float.NaN
        return plan.pose?.clipTime(c.time) ?: along(c.time / plan.duration, clip, 0f..clip.duration)
    }

    private fun moveTime(c: TraversalComponent, clip: MoveClip): Float {
        val move = c.move
        val part = move?.part
        return if (part == null) held(c.time, clip) else along(c.time / move.duration, clip, part)
    }

    private fun pathTime(c: TraversalComponent, clip: MoveClip): Float {
        val path = c.path ?: return Float.NaN
        return along(c.time / path.duration, clip, path.part ?: clip.part(c.state))
    }

    /** [share] of the move, through the [part] of the clip that shows it. */
    private fun along(share: Float, clip: MoveClip, part: ClosedFloatingPointRange<Float>): Float =
        held(part.start + share * (part.endInclusive - part.start), clip)

    private val LOOPS =
        setOf(TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE, TraversalState.SHIMMY)
}

/** A clip without the mark only stands in: it shows his hands let go as he is off the wall. */
private fun jumpBackTime(c: TraversalComponent, clip: MoveClip): Float {
    val letsGo = clip.window(MoveClips.LAND)?.start?.takeIf { clip.mark(MoveClips.OFF) == null }
    return held(c.time + if (letsGo == null) 0f else letsGo - MoveClips.JUMP_BACK_OFF, clip)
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

/** From the body to the clip's hips. */
private fun climbingHips(c: TraversalComponent, behind: Float): Vector3f? {
    if (c.state == TraversalState.GRAB) return c.hipsOntoEdge()
    val (hips, body) = when (c.state) {
        TraversalState.CLIMB_UP -> c.path?.hips to c.path?.at(c.time)
        TraversalState.WALL_RUN -> c.move?.hips to c.move?.at(c.time)
        TraversalState.GET_DOWN -> c.move?.hips to c.move?.at(c.time - behind)
        else -> null to null
    }
    return if (hips == null || body == null) null else MotionWarp.sample(hips, c.time).position.sub(body)
}
