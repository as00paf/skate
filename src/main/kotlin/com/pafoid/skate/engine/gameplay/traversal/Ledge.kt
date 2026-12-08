package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** How ledge grabs, hangs, shimmies, climbs and drops move the body (GPL-56, ANI-33 §3). Lengths in metres. */
@Serializable
data class LedgeTuning(
    /** Seconds from the jump to the hang. */
    @field:Range(min = 0.05) var grabDurationSec: Float = 0.35f,
    /** Seconds from the hang to standing on the top. */
    @field:Range(min = 0.1) var climbDurationSec: Float = 0.9f,
    /** How far the feet hang below the edge, at most (less on a low ledge: they stay [minFootClearance] off the ground). */
    @field:Range(min = 0.5) var hangDrop: Float = 2f,
    /** Lowest the hanging feet go above the ground they jumped from. */
    @field:Range(min = 0.0) var minFootClearance: Float = 0.1f,
    /** Distance from the wall face to the hanging feet's centre. */
    @field:Range(min = 0.05) var wallGap: Float = 0.3f,
    /** Sideways speed along the edge, in m/s. */
    @field:Range(min = 0.0) var shimmySpeed: Float = 1f,
    /** Half the distance between the hands on the edge; the hands never go past the edge's ends. */
    @field:Range(min = 0.05, max = 1.0) var handSpread: Float = 0.25f,
    /** How far onto the top the feet stand after climbing up. */
    @field:Range(min = 0.05) var climbInset: Float = 0.35f,
    /** Stick past this (0..1) shimmies, climbs (forward) or drops (back). */
    @field:Range(min = 0.05, max = 1.0) var stickThreshold: Float = 0.5f,
    /** Speed away from the wall when letting go, in m/s. */
    @field:Range(min = 0.0) var dropPush: Float = 0.5f,
    /** Height of the feet on the wall above the hanging feet, and their spread. */
    @field:Range(min = 0.0) var wallFootHeight: Float = 0.45f,
    @field:Range(min = 0.0) var wallFootSpread: Float = 0.15f,
    /** Height of the hips above the hanging feet (pressed against the wall). */
    @field:Range(min = 0.0) var hipHeight: Float = 0.95f,
    /** The body checked before a grab or a climb: radius and height. */
    @field:Range(min = 0.05) var bodyRadius: Float = 0.25f,
    @field:Range(min = 0.1) var bodyHeight: Float = 1.7f,
)

/** Why a ledge move the character asked for did not start. */
enum class LedgeRefusal {
    /** The edge is shorter than the two hands. */
    EDGE_TOO_SHORT,

    /** Something is in the way of the hanging body. */
    BLOCKED,

    /** No room to stand on the top: the climb up is refused and the character keeps hanging. */
    NO_ROOM,
}

/**
 * A ledge being held (GPL-56): the edge point [edge] where it was grabbed, the wall's [normal] (toward the character),
 * [right] (the character's right along the edge), the hold's offset [offset] along [right] and the free length of the
 * edge either side of [edge] ([minOffset]..[maxOffset]).
 */
class LedgeHold(
    val edge: Vector3f,
    val normal: Vector3f,
    val right: Vector3f,
    val minOffset: Float,
    val maxOffset: Float,
    /** How far the hanging feet are below the edge. */
    val drop: Float,
    val obstacle: GameObject?,
) {
    var offset = 0f

    /** Facing: into the wall. */
    val yaw: Float get() = MotionMath.yawOfDirection(Vector3f(normal).negate())

    /** The hold's point on the edge now. */
    fun point(out: Vector3f = Vector3f()): Vector3f = out.set(edge).fma(offset, right)

    /** Where the feet hang now. */
    fun feet(tuning: LedgeTuning, out: Vector3f = Vector3f()): Vector3f = point(out).fma(tuning.wallGap, normal).sub(0f, drop, 0f)

    fun leftHand(tuning: LedgeTuning) = point().fma(-tuning.handSpread, right)
    fun rightHand(tuning: LedgeTuning) = point().fma(tuning.handSpread, right)

    /** Range of [offset] that keeps both hands on the edge. */
    fun offsetRange(tuning: LedgeTuning): ClosedFloatingPointRange<Float> =
        (minOffset + tuning.handSpread)..(maxOffset - tuning.handSpread)

    /** Where the feet stand on the top after a climb up. */
    fun standing(tuning: LedgeTuning, out: Vector3f = Vector3f()): Vector3f = point(out).fma(-tuning.climbInset, normal)
}

/** An IK goal a move sets this frame (names of the `IkPreset.PARKOUR` chains, see [TraversalGoals]). */
class TraversalGoal(val name: String, val position: Vector3f, val weight: Float)

/** The IK goal names traversal sets: those of the `IkPreset.PARKOUR` chains (ANI-46). */
object TraversalGoals {
    const val LEFT_HAND = "left hand"
    const val RIGHT_HAND = "right hand"
    const val LEFT_FOOT = "left foot"
    const val RIGHT_FOOT = "right foot"
    const val HIPS = "hips"
    val ALL = listOf(LEFT_HAND, RIGHT_HAND, LEFT_FOOT, RIGHT_FOOT, HIPS)
}

/** A path the body follows ([points] by time over [duration] seconds). */
class MovePath(val points: List<WarpPoint>, val duration: Float) {
    fun at(time: Float): Vector3f = MotionWarp.sample(points, time).position
    val end: Vector3f get() = points.last().position
}

/** Ledge moves (pure, over [ScenePhysicsQueries], so a fake world tests them). */
object LedgePlanner {

    /** A [LedgeHold] (with the grab's path from [feet] to the hang), or why there is none. */
    class Grab(val hold: LedgeHold?, val path: MovePath?, val refusal: LedgeRefusal?)

    /**
     * Plans the grab of the sensor's LEDGE [reading] for feet at [feet]: probes along the edge both ways for its ends
     * ([edgeLength]), puts the hang under the edge point, checks the hanging body touches nothing but the ledge, and
     * builds the jump up to it.
     */
    fun grab(
        feet: Vector3f, reading: TraversalResult, tuning: LedgeTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D? = null,
    ): Grab {
        val normal = Vector3f(reading.wallNormal).setComponent(1, 0f)
        if (normal.lengthSquared() < 1e-8f) return Grab(null, null, LedgeRefusal.BLOCKED)
        normal.normalize()
        val facing = Vector3f(normal).negate()
        val right = rightOf(facing)
        val edge = Vector3f(reading.edge)
        val toRight = edgeLength(edge, normal, right, queries, layerMask, exclude)
        val toLeft = edgeLength(edge, normal, Vector3f(right).negate(), queries, layerMask, exclude)
        val height = edge.y - feet.y
        val drop = minOf(tuning.hangDrop, height - tuning.minFootClearance).coerceAtLeast(0f)
        val hold = LedgeHold(edge, normal, right, -toLeft, toRight, drop, reading.gameObject)
        val range = hold.offsetRange(tuning)
        if (range.start > range.endInclusive) return Grab(null, null, LedgeRefusal.EDGE_TOO_SHORT)
        hold.offset = 0f.coerceIn(range.start, range.endInclusive)
        val hang = hold.feet(tuning)
        if (bodyBlocked(hang, hold.yaw, tuning, reading.gameObject, queries, layerMask, exclude)) return Grab(null, null, LedgeRefusal.BLOCKED)
        return Grab(hold, arc(feet, hang, tuning.grabDurationSec), null)
    }

    /**
     * How far the edge at [edge] goes along [dir] (up to [MAX_EDGE]): the top stays at the edge's height and the wall
     * is still there, probed every [EDGE_STEP].
     */
    fun edgeLength(
        edge: Vector3f, normal: Vector3f, dir: Vector3f,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Float {
        var d = EDGE_STEP
        val p = Vector3f()
        while (d <= MAX_EDGE) {
            p.set(edge).fma(d, dir)
            if (!edgeAt(p, normal, queries, layerMask, exclude)) return d - EDGE_STEP
            d += EDGE_STEP
        }
        return MAX_EDGE
    }

    /** True when the edge continues at [p]: a top at its height just behind it, and a wall face just under it. */
    private fun edgeAt(p: Vector3f, normal: Vector3f, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Boolean {
        val overTop = Vector3f(p).fma(-TOP_INSET, normal)
        val top = queries.raycast(Vector3f(overTop).add(0f, PROBE, 0f), Vector3f(overTop).sub(0f, PROBE, 0f), layerMask, exclude) ?: return false
        if (abs(top.point.y - p.y) > HEIGHT_TOLERANCE || top.normal.y < MIN_TOP_UP) return false
        val wallFrom = Vector3f(p).fma(PROBE, normal).sub(0f, WALL_DROP, 0f)
        val wallTo = Vector3f(p).fma(-PROBE, normal).sub(0f, WALL_DROP, 0f)
        return queries.raycast(wallFrom, wallTo, layerMask, exclude) != null
    }

    /** The new offset after shimmying at [stick] (-1..1, + = right) for [dt], kept on the edge. */
    fun shimmy(hold: LedgeHold, stick: Float, tuning: LedgeTuning, dt: Float): Float {
        val range = hold.offsetRange(tuning)
        return (hold.offset + stick.coerceIn(-1f, 1f) * tuning.shimmySpeed * dt).coerceIn(range.start, range.endInclusive)
    }

    /** The climb up from the hang to standing on the top, or null when there is no room to stand there. */
    fun climb(
        hold: LedgeHold, tuning: LedgeTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): MovePath? {
        val stand = hold.standing(tuning)
        if (bodyBlocked(stand, hold.yaw, tuning, hold.obstacle, queries, layerMask, exclude, ignoreObstacle = false)) return null
        val from = hold.feet(tuning)
        // Up the wall to just over the top, then forward onto it.
        val over = Vector3f(from.x, stand.y + CLIMB_LIFT, from.z)
        val duration = tuning.climbDurationSec
        val rise = duration * CLIMB_RISE_SHARE
        val points = (0..PATH_POINTS).map { i ->
            val t = duration * i / PATH_POINTS
            val p = if (t <= rise) Vector3f(from).lerp(over, MotionWarp.ease(t / rise))
            else Vector3f(over).lerp(stand, MotionWarp.ease((t - rise) / (duration - rise)))
            WarpPoint(t, p)
        }
        return MovePath(points, duration)
    }

    /**
     * The IK goals of a ledge move at [time] of [state]: the hands on the edge; the feet on the wall and the hips
     * against it where the wall is there (probed square to it); weights fade in over the grab and out over the climb.
     */
    fun goals(
        hold: LedgeHold, state: TraversalState, time: Float, tuning: LedgeTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): List<TraversalGoal> {
        val (hands, wall) = when (state) {
            TraversalState.GRAB -> MotionWarp.ease(time / tuning.grabDurationSec.coerceAtLeast(1e-3f)).let { it to it }
            TraversalState.HANG, TraversalState.SHIMMY -> 1f to 1f
            TraversalState.CLIMB_UP -> {
                val rise = tuning.climbDurationSec * CLIMB_RISE_SHARE
                val after = ((time - rise) / (tuning.climbDurationSec - rise).coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
                (1f - after) to (1f - time / rise.coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
            }
            else -> return emptyList()
        }
        val feet = hold.feet(tuning)
        fun onWall(name: String, side: Float, height: Float, gap: Float): TraversalGoal {
            val at = Vector3f(feet).fma(side, hold.right).add(0f, height, 0f)
            val hit = queries.raycast(at, Vector3f(at).fma(-(tuning.wallGap + WALL_PROBE), hold.normal), layerMask, exclude)
                ?: return TraversalGoal(name, at, 0f)
            return TraversalGoal(name, Vector3f(hit.point).fma(gap, hold.normal), wall)
        }
        return listOf(
            TraversalGoal(TraversalGoals.LEFT_HAND, hold.leftHand(tuning), hands),
            TraversalGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(tuning), hands),
            onWall(TraversalGoals.LEFT_FOOT, -tuning.wallFootSpread, tuning.wallFootHeight, FOOT_GAP),
            onWall(TraversalGoals.RIGHT_FOOT, tuning.wallFootSpread, tuning.wallFootHeight, FOOT_GAP),
            onWall(TraversalGoals.HIPS, 0f, tuning.hipHeight, HIP_GAP),
        )
    }

    /** Whether the body standing at [feet] overlaps anything but [obstacle] (or anything, unless [ignoreObstacle]). */
    fun bodyBlocked(
        feet: Vector3f, yaw: Float, tuning: LedgeTuning, obstacle: GameObject?,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?, ignoreObstacle: Boolean = true,
    ): Boolean {
        val half = tuning.bodyHeight / 2f
        val center = Vector3f(feet).add(0f, half + VaultTuning.CHECK_LIFT, 0f)
        val shape = ColliderShape.Box(Vector3f(tuning.bodyRadius, half, tuning.bodyRadius))
        return queries.overlap(shape, center, Quaternionf().rotateY(yaw), layerMask, exclude).any { !ignoreObstacle || it !== obstacle }
    }

    /** A jump from [from] to [to] over [duration]: up first (ease out), across evenly. */
    fun arc(from: Vector3f, to: Vector3f, duration: Float): MovePath {
        val points = (0..PATH_POINTS).map { i ->
            val u = i.toFloat() / PATH_POINTS
            val p = Vector3f(from).lerp(to, u)
            p.y = from.y + (to.y - from.y) * sin(u * HALF_PI)
            WarpPoint(duration * u, p)
        }
        return MovePath(points, duration)
    }

    /** The right of a character facing [facing] (right-handed, +Y up: facing +Z, right is -X). */
    fun rightOf(facing: Vector3f): Vector3f = Vector3f(-facing.z, 0f, facing.x).normalize()

    /** Spacing of the probes along the edge, and the longest edge measured. */
    const val EDGE_STEP = 0.05f
    const val MAX_EDGE = 20f

    private const val TOP_INSET = 0.05f
    private const val PROBE = 0.3f
    private const val WALL_DROP = 0.1f
    private const val HEIGHT_TOLERANCE = 0.05f
    private const val MIN_TOP_UP = 0.8f
    private const val CLIMB_LIFT = 0.05f
    /** How far past the hang's wall gap the feet and hips look for the wall, and how far off it they stay (m). */
    private const val WALL_PROBE = 0.3f
    private const val FOOT_GAP = 0.05f
    private const val HIP_GAP = 0.15f
    private const val CLIMB_RISE_SHARE = 0.6f
    private const val PATH_POINTS = 24
    private const val HALF_PI = (PI / 2).toFloat()
}
