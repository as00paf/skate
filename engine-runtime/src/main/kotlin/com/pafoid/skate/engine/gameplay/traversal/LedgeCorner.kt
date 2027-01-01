package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.tan

/**
 * Where the edge on his [left] meets the one on his [right]. He goes round it either way, and may stop on it: [at] is
 * how far right of the corner he is, in metres along the edges. Until he is [span] past it he is on neither edge alone.
 */
@Suppress("TooManyFunctions")
internal class LedgeCorner(
    val left: LedgeHold, val right: LedgeHold, tuning: LedgeTuning,
    /** His feet were on the wall as he came to it, and stay there. */
    val braced: Boolean,
) {
    var at = 0f

    /** Radians, more than 0 round an outer corner. */
    private val turn: Float get() = MotionMath.wrapAngle(right.yaw - left.yaw)
    val outer: Boolean = turn > 0f

    /** Metres from the corner at which he starts to turn. */
    var reach = minOf(reach(turn, tuning), minOf(left.length, right.length) - tuning.handSpread)
        private set

    val span = reach + HANDS_AHEAD
    private val leftEnd = -minOf(span, left.length - tuning.handSpread)
    private val rightEnd = minOf(span, right.length - tuning.handSpread)

    val turning: Boolean get() = abs(at) < reach

    /** Starts him [distance] from the corner. False when he is too near to turn. */
    fun startAt(distance: Float, side: Float): Boolean {
        val starts = distance >= reach - TOO_NEAR
        reach = minOf(reach, distance)
        at = -side * distance
        return starts
    }

    /** [way] metres farther, + = right: what he holds then. The body turns on a longer way than the hands go. */
    fun go(way: Float, tuning: LedgeTuning): LedgeHold {
        if (way == 0f) return hold()
        val ahead = body(at + sign(way) * SLOPE, tuning).distance(body(at, tuning)) / SLOPE
        at += way / maxOf(1f, ahead / BODY_PACE)
        return when {
            way < 0f && at <= leftEnd -> left.also { it.offset = it.maxOffset + at }
            way > 0f && at >= rightEnd -> right.also { it.offset = it.minOffset + at }
            else -> hold()
        }
    }

    fun hold(): LedgeHold {
        val normal = normal(at, reach)
        val side = if (at < 0f) left else right
        val along = LedgePlanner.rightOf(Vector3f(normal).negate())
        return LedgeHold(edge(at, reach), normal, along, 0f, 0f, left.drop, side.obstacle, this)
    }

    /** The edge that ends here and goes to [side], with his place on it; null when he is past its end. */
    fun edgeBefore(side: Float): LedgeHold? {
        val edge = if (side > 0f) left else right
        val end = if (side > 0f) edge.maxOffset else edge.minOffset
        return edge.endingAt(side, end).also { it.offset = end + at }.takeIf { outer && side * at <= 0f }
    }

    /** Over his feet, at the height of the edge. */
    fun body(tuning: LedgeTuning): Vector3f = body(at, tuning)

    fun body(along: Float, tuning: LedgeTuning): Vector3f {
        val gap = tuning.wallGap
        if (outer || abs(along) >= reach) return off(along, gap, reach)
        val off = (gap + INNER_ROOM) / cos(turn / 2f)
        val between = Vector3f(left.normal).add(right.normal).normalize(off).add(edge(0f, reach))
        val u = (along + reach) / (2f * reach)
        val before = off(-reach, gap, reach).lerp(between, u)
        val lift = INNER_LIFT * MotionWarp.ease(2f * minOf(u, 1f - u))
        return before.lerp(between.lerp(off(reach, gap, reach), u), u).add(0f, lift, 0f)
    }

    fun hand(aside: Float, tuning: LedgeTuning): Vector3f {
        val along = (at + aside).coerceIn(-left.length, right.length)
        return off(along, tuning.palmOut, LIMB_TURN).add(0f, tuning.palmUp, 0f)
    }

    /** Away from the wall a hand or foot is on, [aside] metres to the right of him. */
    fun normal(aside: Float): Vector3f = normal(at + aside, LIMB_TURN)

    /** The place of a foot, [gap] off the wall, at the height of the edge. */
    fun foot(aside: Float, gap: Float): Vector3f = off(at + aside, gap, LIMB_TURN)

    private fun off(along: Float, gap: Float, over: Float) = edge(along, over).fma(gap, normal(along, over))

    private fun normal(along: Float, over: Float): Vector3f =
        MotionMath.directionOfYaw(left.yaw + turn * share(along, over)).negate()

    private fun edge(along: Float, over: Float): Vector3f {
        val (hold, corner) = if (along < 0f) left to left.maxOffset else right to right.minOffset
        val height = left.edge.y + (right.edge.y - left.edge.y) * share(along, over)
        return Vector3f(hold.edge).fma(corner + along, hold.right).setComponent(1, height)
    }

    private fun share(along: Float, over: Float) = MotionWarp.ease((along + over) / (2f * over))

    companion object {
        /** Metres from a corner with that [turn] at which he starts to go round it. */
        fun span(turn: Float, tuning: LedgeTuning): Float = reach(turn, tuning) + HANDS_AHEAD

        private fun reach(turn: Float, tuning: LedgeTuning): Float =
            if (turn > 0f) tuning.handSpread + OUTER_ROUNDING else tuning.wallGap * tan(-turn / 2f) + ROUNDING

        /** Metres. */
        private const val OUTER_ROUNDING = 0.1f
        private const val ROUNDING = 0.3f

        /** Metres farther off an inner corner than off one wall, for his knees and elbows. */
        private const val INNER_ROOM = 0.1f

        /** Metres he pulls himself up in the middle of an inner corner, or his hands would not reach the edge. */
        private const val INNER_LIFT = 0.08f

        /** Metres: a hand goes this much farther than where it holds. */
        private const val HANDS_AHEAD = 0.2f

        /** Metres from the corner within which a hand or foot turns to the other wall. */
        private const val LIMB_TURN = 0.1f
        private const val TOO_NEAR = 0.06f

        /** Times the shimmy's own. */
        private const val BODY_PACE = 1.5f
        private const val SLOPE = 0.005f
    }
}

/** Metres from him to the edge's end on his right, or with [side] -1 on his left. */
internal fun LedgeHold.left(side: Float): Float = if (side > 0f) maxOffset - offset else offset - minOffset

internal fun LedgeHold.endingAt(side: Float, end: Float): LedgeHold {
    val (min, max) = if (side > 0f) minOffset to end else end to maxOffset
    return LedgeHold(edge, normal, right, min, max, drop, obstacle).also { it.offset = offset }
}

/** What he comes to as he shimmies: a corner, or a wall he cannot go round, [room] metres ahead. */
internal class EdgeAhead(val corner: LedgeCorner?, val room: Float) {
    companion object {
        val OPEN = EdgeAhead(null, Float.POSITIVE_INFINITY)
    }
}

/**
 * Finds the corners of 60 to 120 degrees on the way along [hold]. [side] is 1 to his right and -1 to his left. Pure
 * over the physics queries.
 */
internal class CornerSearch(
    private val hold: LedgeHold, private val side: Float, private val tuning: LedgeTuning, private val probe: Probe,
) {
    private val way = Vector3f(hold.right).mul(side)

    /** A wall that meets the edge [distance] metres ahead, [turn] radians round from his own. */
    private class Meeting(val distance: Float, val turn: Float, val normal: Vector3f, val obstacle: GameObject?)

    /** He goes [step] metres this frame. */
    fun ahead(step: Float): EdgeAhead {
        val from = hold.point().fma(BESIDE, hold.normal).sub(0f, BELOW, 0f)
        val across = probe.ray(from, Vector3f(from).fma(LOOK, way))
        return when {
            across != null -> inner(across, step)
            hold.left(side) <= LOOK_OUTER + step -> outer(step)
            else -> EdgeAhead.OPEN
        }
    }

    private fun inner(wall: PhysicsHit, step: Float): EdgeAhead {
        val meeting = meeting(wall)
        return when {
            meeting == null -> EdgeAhead.OPEN
            meeting.turn !in TURNS -> EdgeAhead(null, meeting.distance)
            meeting.distance - step > LedgeCorner.span(-meeting.turn, tuning) -> EdgeAhead.OPEN
            else -> EdgeAhead(corner(meeting), meeting.distance)
        }
    }

    private fun outer(step: Float): EdgeAhead {
        val end = hold.left(side)
        val from = hold.point().fma(end + PAST, way).fma(-BESIDE, hold.normal).sub(0f, BELOW, 0f)
        val corner = probe.ray(from, Vector3f(from).fma(-2f * PAST, way))?.let(::meeting)
            ?.takeIf { it.distance - end in END_SLACK && it.turn in TURNS }
            ?.takeIf { it.distance - step <= LedgeCorner.span(it.turn, tuning) }
            ?.let(::corner)
        return if (corner == null) EdgeAhead.OPEN else EdgeAhead(corner, end)
    }

    /** Where the edge meets the face of [wall]; null when it does not. */
    private fun meeting(wall: PhysicsHit): Meeting? {
        val normal = Vector3f(wall.normal).setComponent(1, 0f).takeIf { it.length() > UPRIGHT }?.normalize()
        val slope = normal?.dot(way) ?: 0f
        if (normal == null || abs(slope) < MIN_SLOPE) return null
        val distance = Vector3f(wall.point).sub(hold.point()).dot(normal) / slope
        return Meeting(distance, acos(normal.dot(hold.normal).coerceIn(-1f, 1f)), normal, wall.gameObject)
    }

    private fun corner(meeting: Meeting): LedgeCorner? = nextHold(meeting)?.let { next ->
        val here = hold.endingAt(side, hold.offset + side * meeting.distance)
        val (left, right) = if (side > 0f) here to next else next to here
        LedgeCorner(left, right, tuning, hold.braced(tuning, probe))
            .takeIf { free(it) && it.startAt(meeting.distance, side) }
    }

    private fun free(corner: LedgeCorner): Boolean {
        val past = side * corner.reach
        val places = if (corner.outer) listOf(0f, past) else listOf(past)
        return places.none { along ->
            corner.at = along
            val there = corner.hold()
            LedgePlanner.bodyBlocked(
                there.feet(tuning), there.yaw, tuning, null, probe.queries, probe.layerMask, probe.exclude,
                ignoreObstacle = false,
            )
        }
    }

    /** The edge that goes on from there; null when its top is not level with this one, or too short. */
    private fun nextHold(meeting: Meeting): LedgeHold? {
        val normal = meeting.normal
        val right = LedgePlanner.rightOf(Vector3f(normal).negate())
        val on = Vector3f(right).mul(side)
        val at = hold.point().fma(meeting.distance, way)
        val over = Vector3f(at).fma(BESIDE, on).fma(-BESIDE / 2f, normal)
        val top = probe.ray(Vector3f(over).add(0f, PAST, 0f), Vector3f(over).sub(0f, PAST, 0f))?.point
            ?.takeIf { abs(it.y - at.y) <= LedgePlanner.HEIGHT_TOLERANCE }
        val needed = 2f * tuning.handSpread
        return top?.let { at.setComponent(1, it.y) }
            ?.let { LedgePlanner.edgeLength(it, normal, on, probe.queries, probe.layerMask, probe.exclude) }
            ?.takeIf { it >= needed - LedgePlanner.EDGE_STEP - END_ERROR }
            ?.let { found ->
                val length = maxOf(found, needed)
                val (min, max) = if (side > 0f) 0f to length else -length to 0f
                LedgeHold(at, normal, right, min, max, hold.drop, meeting.obstacle)
            }
    }

    private companion object {
        /** Metres in front of or behind a face, and under the top, where the rays go. */
        const val BESIDE = 0.1f
        const val BELOW = 0.1f
        const val PAST = 0.3f

        /** Farther than any corner is when he starts to go round it. */
        const val LOOK = 1.2f
        const val LOOK_OUTER = 0.7f

        /** The edge's end is measured in steps, so it is a little farther than it says. */
        const val END_ERROR = 0.02f
        val END_SLACK = -END_ERROR..LedgePlanner.EDGE_STEP + END_ERROR
        val TURNS = radians(59)..radians(121)
        const val MIN_SLOPE = 0.1f
        const val UPRIGHT = 0.9f

        fun radians(degrees: Int) = (degrees * PI / 180).toFloat()
    }
}

/** The way he went into a corner, which he keeps: round it the same [stick] points at the new wall, or away from it. */
internal class KeptWay(val side: Float, private val stick: Vector2f) {

    /** Null once the stick is let go or turned by more than 60 degrees; the other way once it points back. */
    fun after(now: Vector2f, threshold: Float): KeptWay? {
        val length = now.length()
        if (length < threshold) return null
        val along = now.dot(stick) / (length * stick.length())
        return when {
            along >= SAME_WAY -> this
            along <= -SAME_WAY -> KeptWay(-side, Vector2f(now))
            else -> null
        }
    }

    private companion object {
        /** Cosine of 60 degrees, and a little for rounding. */
        const val SAME_WAY = 0.4999f
    }
}
