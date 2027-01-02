package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.animation.hold.HandShape
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Lengths in metres. */
@Serializable
data class LedgeTuning(
    @field:Range(min = 0.05) var grabDurationSec: Float = 0.25f,
    @field:Range(min = 0.1) var climbDurationSec: Float = 0.7f,
    /** At most; less on a low ledge, keeping [minFootClearance] off the ground. */
    @field:Range(min = 0.5) var hangDrop: Float = 2f,
    /** Above the ground they jumped from. */
    @field:Range(min = 0.0) var minFootClearance: Float = 0.1f,
    @field:Range(min = 0.05) var wallGap: Float = 0.3f,
    /** m/s. */
    @field:Range(min = 0.0) var shimmySpeed: Float = 1.5f,
    /** The hands never go past the edge's ends. */
    @field:Range(min = 0.05, max = 1.0) var handSpread: Float = 0.25f,
    /** How far the wrists are over the edge: the palms lie on it, and the hands are not in the wall. */
    @field:Range(min = 0.0, max = 0.2) var palmUp: Float = 0.03f,
    /** How far the wrists are in front of the edge. */
    @field:Range(min = 0.0, max = 0.2) var palmOut: Float = 0.03f,
    @field:Range(min = 0.05) var climbInset: Float = 0.35f,
    /** 0..1: shimmies, climbs (forward) or drops (back). */
    @field:Range(min = 0.05, max = 1.0) var stickThreshold: Float = 0.5f,
    /** m/s. */
    @field:Range(min = 0.0) var dropPush: Float = 0.5f,
    /** Also their spread. */
    @field:Range(min = 0.0) var wallFootHeight: Float = 0.45f,
    @field:Range(min = 0.0) var wallFootSpread: Float = 0.2f,
    /** Close to the wall. */
    @field:Range(min = 0.0) var hipHeight: Float = 1.06f,
    /** Checked before a grab or a climb. */
    @field:Range(min = 0.05) var bodyRadius: Float = 0.25f,
    @field:Range(min = 0.1) var bodyHeight: Float = 1.7f,
) {
    /** From the edge to the wrist of a hand that holds it. [normal] points away from the wall. */
    fun palm(normal: Vector3f): Vector3f = Vector3f(normal).mul(palmOut).add(0f, palmUp, 0f)
}

enum class LedgeRefusal {
    EDGE_TOO_SHORT,

    BLOCKED,

    /** The climb up is refused and the character keeps hanging. */
    NO_ROOM,
}

/** [normal] points toward the character; [offset] runs along [right] within [minOffset]..[maxOffset]. */
@Suppress("LongParameterList")
class LedgeHold internal constructor(
    val edge: Vector3f,
    val normal: Vector3f,
    val right: Vector3f,
    val minOffset: Float,
    val maxOffset: Float,
    val drop: Float,
    val obstacle: GameObject?,
    /** The corner he is on. Then [edge], [normal] and [right] are those of his own place on it. */
    internal val corner: LedgeCorner?,
) {
    constructor(
        edge: Vector3f, normal: Vector3f, right: Vector3f, minOffset: Float, maxOffset: Float, drop: Float,
        obstacle: GameObject?,
    ) : this(edge, normal, right, minOffset, maxOffset, drop, obstacle, null)

    var offset = 0f

    internal val length: Float get() = maxOffset - minOffset

    /** Into the wall. */
    val yaw: Float get() = MotionMath.yawOfDirection(Vector3f(normal).negate())

    fun point(out: Vector3f = Vector3f()): Vector3f = out.set(edge).fma(offset, right)

    fun feet(tuning: LedgeTuning, out: Vector3f = Vector3f()): Vector3f {
        if (corner == null) point(out).fma(tuning.wallGap, normal) else out.set(corner.body(tuning))
        return out.sub(0f, drop, 0f)
    }

    fun leftHand(tuning: LedgeTuning): Vector3f = hand(-tuning.handSpread, tuning)
    fun rightHand(tuning: LedgeTuning): Vector3f = hand(tuning.handSpread, tuning)

    /** The wrist of a hand on the edge, [aside] metres to the right of him, never past the edge's ends. */
    internal fun hand(aside: Float, tuning: LedgeTuning): Vector3f {
        if (corner != null) return corner.hand(aside, tuning)
        val along = maxOf(minOffset, minOf(maxOffset, offset + aside))
        return Vector3f(edge).fma(along, right).add(tuning.palm(normal))
    }

    /** Away from the wall where that hand is. */
    internal fun handNormal(aside: Float): Vector3f = corner?.normal(aside) ?: Vector3f(normal)

    /** Keeps both hands on the edge. */
    fun offsetRange(tuning: LedgeTuning): ClosedFloatingPointRange<Float> =
        (minOffset + tuning.handSpread)..(maxOffset - tuning.handSpread)

    /** There is wall under both feet: he hangs with them on it. */
    internal fun braced(tuning: LedgeTuning, probe: Probe): Boolean {
        if (corner != null) return corner.braced
        val feet = feet(tuning).add(0f, tuning.wallFootHeight, 0f)
        return listOf(-tuning.wallFootSpread, tuning.wallFootSpread).all { side ->
            val from = Vector3f(feet).fma(side, right)
            probe.ray(from, Vector3f(from).fma(-tuning.wallGap - FLUSH, normal)) != null
        }
    }

    private companion object {
        /** Metres: a wall set back farther than this from the edge is out of the feet's reach. */
        const val FLUSH = 0.05f
    }
}

/** Names of the `IkPreset.PARKOUR` chains, see [TraversalGoals]. */
class TraversalGoal(
    val name: String,
    val position: Vector3f,
    val weight: Float,
    /** Null: as the clip turns the hand or foot. */
    val rotation: Quaternionf? = null,
    /** The elbow or knee bends toward it; null: as in the clip. */
    val bend: Vector3f? = null,
    /** Null: the fingers stay as in the clip. */
    val handShape: HandShape? = null,
) {
    /** [share] of the way from this one to [next]. */
    fun toward(next: TraversalGoal, share: Float) =
        TraversalGoal(name, Vector3f(position).lerp(next.position, share), weight + (next.weight - weight) * share)

    /** From the space of a character at [world]. */
    fun inWorld(world: Matrix4f) = TraversalGoal(
        name, world.transformPosition(Vector3f(position)), weight,
        rotation?.let { world.getUnnormalizedRotation(Quaternionf()).normalize().mul(it) },
        bend?.let { world.transformPosition(Vector3f(it)) }, handShape,
    )
}

/** Places goals on the wall facing [normal]: a ray into it, at most [depth] long. */
class WallProbe(
    private val normal: Vector3f,
    private val depth: Float,
    private val queries: ScenePhysicsQueries,
    private val layerMask: Int,
    private val exclude: IPhysicsBody3D?,
) {
    /** The wall point the ray from [at] finds, [gap] off it; at [at] with weight 0 when there is no wall. */
    fun goal(name: String, at: Vector3f, gap: Float, weight: Float): TraversalGoal {
        val hit = queries.raycast(at, Vector3f(at).fma(-depth, normal), layerMask, exclude)
            ?: return TraversalGoal(name, at, 0f)
        return TraversalGoal(name, Vector3f(hit.point).fma(gap, normal), weight)
    }
}

object TraversalGoals {
    const val LEFT_HAND = "left hand"
    const val RIGHT_HAND = "right hand"
    const val LEFT_FOOT = "left foot"
    const val RIGHT_FOOT = "right foot"
    const val HIPS = "hips"

    /** Set every frame, so not in [ALL]. */
    const val LOOK = "look"
    val ALL = listOf(LEFT_HAND, RIGHT_HAND, LEFT_FOOT, RIGHT_FOOT, HIPS)

    private val LIMBS = mapOf(
        HumanoidBone.LEFT_HAND to LEFT_HAND, HumanoidBone.RIGHT_HAND to RIGHT_HAND,
        HumanoidBone.LEFT_FOOT to LEFT_FOOT, HumanoidBone.RIGHT_FOOT to RIGHT_FOOT,
    )

    /** Bone index by goal name. */
    fun limbBones(skeleton: Skeleton): Map<String, Int> = skeleton.getAllBones()
        .mapNotNull { bone -> LIMBS[HumanoidBone.fromName(bone.name)]?.let { it to bone.index } }
        .toMap()
}

class MovePath(
    val points: List<WarpPoint>,
    val duration: Float,
    /** The clip's own path, which the pose keeps to while the body goes along [points]; null without a clip. */
    val hips: List<WarpPoint>? = null,
    /** Seconds of the clip that show the move; null: the part its state usually shows. */
    val part: ClosedFloatingPointRange<Float>? = null,
    /** Seconds from when his feet are on the top, so he may run on. */
    val free: Float = duration,
) {
    fun at(time: Float): Vector3f = MotionWarp.sample(points, time).position
    val end: Vector3f get() = points.last().position

    /**
     * The pose, and the body with [bodyToo], starts at [feet], where the character is, and joins its path within
     * [seconds].
     */
    fun startingAt(feet: Vector3f, seconds: Float, bodyToo: Boolean = false): MovePath {
        val gap = Vector3f(feet).sub(points.first().position)
        fun joined(path: List<WarpPoint>) = path.map { p ->
            val left = 1f - MotionWarp.ease(p.time / seconds)
            WarpPoint(p.time, Vector3f(p.position).fma(left, gap), p.yaw)
        }
        return MovePath(if (bodyToo) joined(points) else points, duration, hips?.let(::joined), part, free)
    }
}

/** Pure over [ScenePhysicsQueries], so a fake world tests it. */
object LedgePlanner {

    class Grab(val hold: LedgeHold?, val path: MovePath?, val refusal: LedgeRefusal?)

    /**
     * Probes the edge both ways for its ends and checks the hanging body touches nothing but the ledge. He hangs with
     * his feet over [floor], a height.
     */
    @Suppress("LongParameterList")
    fun grab(
        feet: Vector3f, reading: TraversalResult, tuning: LedgeTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D? = null, floor: Float = feet.y,
    ): Grab {
        val normal = Vector3f(reading.wallNormal).setComponent(1, 0f)
        if (normal.lengthSquared() < 1e-8f) return Grab(null, null, LedgeRefusal.BLOCKED)
        normal.normalize()
        val hold = holdOn(reading, normal, tuning, floor, Probe(queries, layerMask, exclude))
        val range = hold.offsetRange(tuning)
        val fits = range.start <= range.endInclusive
        if (fits) hold.offset = 0f.coerceIn(range.start, range.endInclusive)
        val hang = hold.feet(tuning)
        return when {
            !fits -> Grab(null, null, LedgeRefusal.EDGE_TOO_SHORT)
            bodyBlocked(hang, hold.yaw, tuning, reading.gameObject, queries, layerMask, exclude) ->
                Grab(null, null, LedgeRefusal.BLOCKED)
            else -> Grab(hold, arc(feet, hang, tuning.grabDurationSec), null)
        }
    }

    /** Up to [MAX_EDGE]: the top stays at the edge's height and the wall is still there. */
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

    private fun edgeAt(p: Vector3f, normal: Vector3f, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Boolean {
        val overTop = Vector3f(p).fma(-TOP_INSET, normal)
        val top = queries.raycast(Vector3f(overTop).add(0f, PROBE, 0f), Vector3f(overTop).sub(0f, PROBE, 0f), layerMask, exclude) ?: return false
        if (abs(top.point.y - p.y) > HEIGHT_TOLERANCE || top.normal.y < MIN_TOP_UP) return false
        val wallFrom = Vector3f(p).fma(PROBE, normal).sub(0f, WALL_DROP, 0f)
        val wallTo = Vector3f(p).fma(-PROBE, normal).sub(0f, WALL_DROP, 0f)
        return queries.raycast(wallFrom, wallTo, layerMask, exclude) != null
    }

    /** [stick] -1..1, + = right; kept on the edge. */
    fun shimmy(hold: LedgeHold, stick: Float, tuning: LedgeTuning, dt: Float): Float {
        val range = hold.offsetRange(tuning)
        if (range.isEmpty()) return hold.offset
        return (hold.offset + stick.coerceIn(-1f, 1f) * tuning.shimmySpeed * dt).coerceIn(range.start, range.endInclusive)
    }

    /** Null when there is no room to stand on the top. */
    fun climb(
        hold: LedgeHold, tuning: LedgeTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): MovePath? {
        val edge = hold.point()
        val top = Probe(queries, layerMask, exclude).standOn(edge, hold.normal, tuning.climbInset, tuning.bodyRadius)
        val stand = top.feet
        val blocked = bodyBlocked(
            stand, hold.yaw, tuning, hold.obstacle, queries, layerMask, exclude,
            ignoreObstacle = false, rise = top.rise,
        )
        if (blocked) return null
        val from = hold.feet(tuning)
        val overEdge = edge.y + (edge.y - stand.y) * tuning.wallGap / tuning.climbInset
        val over = Vector3f(from.x, maxOf(overEdge, stand.y) + CLIMB_LIFT, from.z)
        val duration = tuning.climbDurationSec
        val rise = duration * CLIMB_RISE_SHARE
        val points = (0..PATH_POINTS).map { i ->
            val t = duration * i / PATH_POINTS
            val p = if (t <= rise) Vector3f(from).lerp(over, MotionWarp.ease(t / rise))
            else Vector3f(over).lerp(stand, MotionWarp.ease((t - rise) / (duration - rise)))
            WarpPoint(t, p)
        }
        val free = EarlyExit.from(points, tuning.climbInset) { MotionWarp.sample(points, it).position.y - stand.y }
        return MovePath(points, duration, free = free)
    }

    /**
     * [built] with the path of [clip] for the pose, so hips, hands and edge agree; null when it cannot be bent onto the
     * top. The hips start [CLIMB_HIP_GAP] off the wall. The clip climbs out of a full hang: [low] shows only its last
     * part, for an edge the character already stands at with his chest.
     */
    @Suppress("LongParameterList")
    fun climbOn(
        clip: MoveClip, hold: LedgeHold, built: MovePath, limits: WarpLimits, tuning: LedgeTuning, low: Boolean = false,
    ): MovePath? {
        val rise = built.end.y - built.points.first().position.y
        val part = if (low) clip.lastRise(rise) else clip.part(TraversalState.CLIMB_UP)
        val move = clip.fitted(part, built.duration)
        val window = WarpWindow(MoveClips.TOP, 0f, move.duration, vertical = true)
        val top = MoveClip(move.name, move.duration, move.path, listOf(window))
        val from = Vector3f(built.points.first().position).fma(CLIMB_HIP_GAP - tuning.wallGap, hold.normal)
        val points = top.warped(from, hold.yaw, mapOf(MoveClips.TOP to built.end), limits)
        if (points.last().position.distance(built.end) > CLIMB_TOLERANCE) return null
        val pace = (part.endInclusive - part.start) / built.duration
        val free = EarlyExit.from(built.points, tuning.climbInset) { time ->
            val hips = MotionWarp.sample(points, time).position.y
            hips + (clip.feet?.lift(part.start + time * pace) ?: 0f) - built.end.y
        }
        return MovePath(built.points, built.duration, hips = points, part = part, free = free)
    }

    /** Weights fade in over the grab and out over the climb; feet and hips only where the wall is there. */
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
                (1f - after) to (1f - time / OFF_THE_WALL).coerceIn(0f, 1f)
            }
            else -> return emptyList()
        }
        val feet = hold.feet(tuning)
        val probe = WallProbe(hold.normal, tuning.wallGap + WALL_PROBE, queries, layerMask, exclude)
        fun onWall(name: String, side: Float, height: Float, gap: Float): TraversalGoal {
            val from = Vector3f(feet).fma(side, hold.right).add(0f, height, 0f)
            val corner = hold.corner?.takeIf { it.turning } ?: return probe.goal(name, from, gap, wall)
            val place = if (side == 0f) {
                from.fma(gap - tuning.wallGap, hold.normal)
            } else {
                corner.foot(side, gap).setComponent(1, from.y)
            }
            val inside = Vector3f(place).fma(-gap - WALL_PROBE, hold.handNormal(side))
            val there = queries.raycast(place, inside, layerMask, exclude) != null
            return TraversalGoal(name, place, if (there) wall else 0f)
        }
        return listOf(
            TraversalGoal(TraversalGoals.LEFT_HAND, hold.leftHand(tuning), hands),
            TraversalGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(tuning), hands),
            onWall(TraversalGoals.LEFT_FOOT, -tuning.wallFootSpread, tuning.wallFootHeight, FOOT_GAP),
            onWall(TraversalGoals.RIGHT_FOOT, tuning.wallFootSpread, tuning.wallFootHeight, FOOT_GAP),
            onWall(TraversalGoals.HIPS, 0f, tuning.hipHeight, HIP_GAP),
        )
    }

    /** [rise]: how much of the body's lower end, in metres, is left out, as a sloping floor is there. */
    @Suppress("LongParameterList")
    fun bodyBlocked(
        feet: Vector3f, yaw: Float, tuning: LedgeTuning, obstacle: GameObject?,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?, ignoreObstacle: Boolean = true,
        rise: Float = 0f,
    ): Boolean {
        val half = (tuning.bodyHeight - rise) / 2f
        val center = Vector3f(feet).add(0f, rise + half + VaultTuning.CHECK_LIFT, 0f)
        val shape = ColliderShape.Box(Vector3f(tuning.bodyRadius, half, tuning.bodyRadius))
        return queries.overlap(shape, center, Quaternionf().rotateY(yaw), layerMask, exclude).any { !ignoreObstacle || it !== obstacle }
    }

    /** Up first (ease out), across evenly. */
    fun arc(from: Vector3f, to: Vector3f, duration: Float): MovePath {
        val points = (0..PATH_POINTS).map { i ->
            val u = i.toFloat() / PATH_POINTS
            val p = Vector3f(from).lerp(to, u)
            p.y = from.y + (to.y - from.y) * sin(u * HALF_PI)
            WarpPoint(duration * u, p)
        }
        return MovePath(points, duration)
    }

    /** Right-handed, +Y up: facing +Z, right is -X. */
    fun rightOf(facing: Vector3f): Vector3f = Vector3f(-facing.z, 0f, facing.x).normalize()

    const val EDGE_STEP = 0.05f
    const val MAX_EDGE = 20f

    private const val TOP_INSET = 0.05f
    private const val PROBE = 0.3f
    private const val WALL_DROP = 0.1f
    internal const val HEIGHT_TOLERANCE = 0.05f
    private const val MIN_TOP_UP = 0.8f
    private const val CLIMB_LIFT = 0.05f
    /** Metres past the wall gap the feet and hips look for the wall, and how far off it they stay. */
    private const val WALL_PROBE = 0.3f
    private const val FOOT_GAP = 0.27f
    private const val HIP_GAP = 0.25f
    private const val CLIMB_HIP_GAP = 0.15f
    private const val CLIMB_RISE_SHARE = 0.6f
    private const val CLIMB_TOLERANCE = 0.02f

    /** Seconds: the climb lifts the hips and feet off their place on the wall. */
    private const val OFF_THE_WALL = 0.15f
    private const val PATH_POINTS = 24
    private const val HALF_PI = (PI / 2).toFloat()
}

private fun holdOn(
    reading: TraversalResult, normal: Vector3f, tuning: LedgeTuning, floor: Float, probe: Probe,
): LedgeHold {
    val facing = Vector3f(normal).negate()
    val right = LedgePlanner.rightOf(facing)
    val edge = Vector3f(reading.edge)
    val toRight = LedgePlanner.edgeLength(edge, normal, right, probe.queries, probe.layerMask, probe.exclude)
    val left = Vector3f(right).negate()
    val toLeft = LedgePlanner.edgeLength(edge, normal, left, probe.queries, probe.layerMask, probe.exclude)
    val height = edge.y - floor
    val drop = minOf(tuning.hangDrop, height - tuning.minFootClearance).coerceAtLeast(0f)
    return LedgeHold(edge, normal, right, -toLeft, toRight, drop, reading.gameObject)
}
