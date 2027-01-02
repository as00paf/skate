package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.atan

/** Lengths in metres, speeds in m/s. */
@Serializable
data class ClimbTuning(
    /** Lower ones it walks over. */
    @field:Range(min = 0.0) var stepUpMinHeight: Float = 0.25f,
    /** Faster, it runs over the step without a STEP_UP. */
    @field:Range(min = 0.0) var stepUpMaxSpeed: Float = 3f,
    @field:Range(min = 0.05) var stepInset: Float = 0.3f,
    /** From this speed a jump at a ledge runs up the wall instead of grabbing it. */
    @field:Range(min = 0.0) var wallRunSpeed: Float = 4f,
    /** Lower ledges are grabbed. */
    @field:Range(min = 0.0) var wallRunMinHeight: Float = 1.4f,
    /** The clip starts about 2.6 m from the wall. */
    @field:Range(min = 0.5) var wallRunReach: Float = 3f,
    /** Also the height of that probe above the feet. */
    @field:Range(min = 0.1) var climbReach: Float = 0.8f,
    @field:Range(min = 0.1) var climbProbeHeight: Float = 1f,
    @field:Range(min = 0.05) var wallGap: Float = 0.3f,
    /** When the wall ends below the hands, the top is reached. */
    @field:Range(min = 0.5) var handHeight: Float = 1.9f,
    /** Half the distance between the hands, and between the feet. */
    @field:Range(min = 0.0) var handSpread: Float = 0.25f,
    @field:Range(min = 0.0) var footSpread: Float = 0.15f,
    @field:Range(min = 0.0) var footHeight: Float = 0.4f,
    /** Share of each window's movement. */
    @field:Range(min = 0.0, max = 3.0) var maxStretch: Float = 0.75f,
    /** Crouch held on a pole slides down this fast. */
    @field:Range(min = 0.0) var poleSlideSpeed: Float = 6f,
    /** Jumping off a pole: away from it, and up. */
    @field:Range(min = 0.0) var poleJumpSpeed: Float = 4f,
    @field:Range(min = 0.0) var poleJumpUp: Float = 3.5f,
    /** From the feet at the top of a pole to a deck he steps onto. */
    @field:Range(min = 0.0) var poleDeckReach: Float = 1.2f,
) {
    val limits: WarpLimits get() = WarpLimits(stretch = maxStretch, maxYawDegrees = 180f)
}

enum class ClimbRefusal {
    WARP,

    NO_ROOM,
}

/**
 * [normal] points toward the character. [slope]: metres the face goes away from him per metre up; negative when it
 * hangs over him.
 */
class ClimbHold(
    val kind: ClimbKind, val normal: Vector3f, feet: Vector3f, val obstacle: GameObject?, val slope: Float = 0f,
) {
    val feet = Vector3f(feet)

    /** Radians: how far he leans forward to keep along the face. */
    val lean: Float get() = atan(slope)

    /** By goal name ([TraversalGoals]). */
    internal val grips = HashMap<String, LimbGrip>()

    /** Seconds since he caught it. */
    internal var time = 0f

    /** On a pole only. */
    var pole: PoleMotion? = null
        internal set

    /** Into the wall. */
    val yaw: Float get() = MotionMath.yawOfDirection(Vector3f(normal).negate())
    val right: Vector3f get() = LedgePlanner.rightOf(Vector3f(normal).negate())

    /** The feet [rise] metres farther up the face. */
    fun up(rise: Float): Vector3f = Vector3f(feet).add(0f, rise, 0f).fma(-slope * rise, normal)
}

/**
 * The body leaves at [exit] (m/s) at [release] seconds. [hips]: the clip's own path, which the pose keeps to where it
 * crouches and the body stands; null: the pose follows the body.
 */
class ClipMove(
    val path: List<WarpPoint>, val duration: Float, val exit: Vector3f, val release: Float = duration,
    val hips: List<WarpPoint>? = null,
    /** What it is played on. */
    val obstacle: GameObject? = null,
) {
    /** Radians, 0 = +Z. */
    var yaw: Float = path.first().yaw
        internal set

    /** Seconds from when his feet are on the top, so he may run on; never for a move that does not end on one. */
    var free: Float = Float.POSITIVE_INFINITY
        internal set

    /** Of the clip, in seconds, over the whole move; null: the clip from its start, at its own pace. */
    var part: ClosedFloatingPointRange<Float>? = null
        internal set

    fun at(time: Float): Vector3f = MotionWarp.sample(path, time).position
}

/** Pure over [ScenePhysicsQueries], so a fake world tests it. */
object ClimbPlanner {

    class Plan(val move: ClipMove?, val refusal: ClimbRefusal?)

    /**
     * Null when it is not one step: no face square ahead, or the tread behind the face or the ground before it is not
     * where one step puts them (a flight of stairs, which the character walks up).
     */
    fun stepUp(
        feet: Vector3f, forward: Vector3f, speed: Float, reading: TraversalResult, clip: MoveClip, tuning: ClimbTuning,
        body: LedgeTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Plan? {
        val dir = Vector3f(forward).setComponent(1, 0f).normalize()
        val from = Vector3f(feet).add(0f, reading.height / 2f, 0f)
        val face = queries.raycast(from, Vector3f(from).fma(reading.distance + FACE_PROBE, dir), layerMask, exclude)
            ?.takeIf { abs(it.normal.y) < WALL_MAX_UP } ?: return null
        dir.set(face.normal).setComponent(1, 0f).normalize().negate()
        val edge = Vector3f(face.point)
        val behind = Vector3f(edge).fma(TOP_INSET, dir)
        val tread = queries.raycast(Vector3f(behind.x, reading.edge.y + TOP_ABOVE, behind.z), Vector3f(behind.x, feet.y, behind.z), layerMask, exclude)
        if (tread == null || abs(tread.point.y - reading.edge.y) > STEP_TOLERANCE) return null
        val before = Vector3f(edge).fma(-TOP_INSET, dir)
        val floor = queries.raycast(Vector3f(before.x, reading.edge.y - TOP_INSET, before.z), Vector3f(before.x, feet.y - TOP_BELOW, before.z), layerMask, exclude)
        if (floor == null || abs(floor.point.y - feet.y) > STEP_TOLERANCE) return null
        val target = Vector3f(edge).fma(tuning.stepInset, dir).also { it.y = reading.edge.y }
        val yaw = MotionMath.yawOfDirection(dir)
        if (LedgePlanner.bodyBlocked(target, yaw, body, reading.gameObject, queries, layerMask, exclude, ignoreObstacle = false)) {
            return Plan(null, ClimbRefusal.NO_ROOM)
        }
        val path = clip.warped(feet, yaw, mapOf(MoveClips.TOP to target), tuning.limits)
        if (!reaches(path, clip, MoveClips.TOP, target)) return Plan(null, ClimbRefusal.WARP)
        val onTop = pinAfterWindows(path, clip, target.y)
        val free = freeFrom(clip, onTop, onTop, tuning.stepInset)
        val exit = Vector3f(dir).mul(speed.coerceAtLeast(0f))
        return Plan(ClipMove(onTop, clip.duration, exit, obstacle = reading.gameObject).also { it.free = free }, null)
    }

    /**
     * The "ledge" window puts the body where [clip]'s hands catch the edge; the feet end [LedgeTuning.climbInset] onto
     * the top. [clip]'s own edge is where it stands at the end of "top", less the inset; "ledge" keeps its place to it.
     */
    fun wallRun(
        feet: Vector3f, edge: Vector3f, wallNormal: Vector3f, obstacle: GameObject?, clip: MoveClip, tuning: ClimbTuning,
        body: LedgeTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Plan {
        val dir = Vector3f(wallNormal).setComponent(1, 0f)
        if (dir.lengthSquared() < 1e-8f) return Plan(null, ClimbRefusal.WARP)
        dir.normalize().negate()
        val yaw = MotionMath.yawOfDirection(dir)
        val top = Probe(queries, layerMask, exclude)
            .standOn(edge, Vector3f(dir).negate(), body.climbInset, body.bodyRadius)
        val stand = top.feet
        val blocked = LedgePlanner.bodyBlocked(
            stand, yaw, body, obstacle, queries, layerMask, exclude, ignoreObstacle = false, rise = top.rise,
        )
        if (blocked) {
            return Plan(null, ClimbRefusal.NO_ROOM)
        }
        val path = ontoTop(clip, feet, stand, yaw, 0f, tuning.limits)
            ?: return Plan(null, ClimbRefusal.WARP)
        val hips = crouchedOntoTop(clip, feet, stand, yaw, tuning.limits)
        val onTop = pinAfterWindows(path, clip, stand.y)
        val free = freeFrom(clip, onTop, hips ?: onTop, body.climbInset)
        return Plan(ClipMove(onTop, clip.duration, Vector3f(), hips = hips).also { it.free = free }, null)
    }

    private fun freeFrom(clip: MoveClip, body: List<WarpPoint>, hips: List<WarpPoint>, inset: Float): Float =
        EarlyExit.from(body, inset) { time ->
            MotionWarp.sample(hips, time).position.y + (clip.feet?.lift(time) ?: 0f) - body.last().position.y
        }

    /** Null when the clip does not bend that far. [lift]: the lower foot over the hips' path at the end of "top". */
    @Suppress("LongParameterList")
    private fun ontoTop(
        clip: MoveClip, feet: Vector3f, stand: Vector3f, yaw: Float, lift: Float, limits: WarpLimits,
    ): List<WarpPoint>? {
        val targets = HashMap<String, Vector3f>()
        targets[MoveClips.TOP] = Vector3f(stand).sub(0f, lift, 0f)
        val top = clip.window(MoveClips.TOP)
        val ledge = clip.window(MoveClips.LEDGE)
        if (top != null && ledge != null) {
            val fromTop = clip.at(ledge.end).sub(clip.at(top.end)).sub(0f, lift, 0f)
            targets[MoveClips.LEDGE] = Vector3f(stand).add(fromTop.rotateY(yaw))
        }
        val path = clip.warped(feet, yaw, targets, limits)
        return path.takeIf { targets.all { (name, target) -> reaches(path, clip, name, target) } }
    }

    /** The feet, not the hips of a man who stands, come onto the top, and stay on it while the hips settle. */
    private fun crouchedOntoTop(
        clip: MoveClip, feet: Vector3f, stand: Vector3f, yaw: Float, limits: WarpLimits,
    ): List<WarpPoint>? {
        val end = clip.window(MoveClips.TOP)?.end
        val own = clip.feet
        if (end == null || own == null) return null
        return ontoTop(clip, feet, stand, yaw, own.lift(end), limits)?.map { p ->
            if (p.time <= end) return@map p
            WarpPoint(p.time, Vector3f(p.position.x, stand.y - own.lift(p.time), p.position.z), p.yaw)
        }
    }

    /** The hands leave at the start of the "land" window, else [DROP_RELEASE]; then the body falls, pushed off the wall. */
    fun drop(hold: LedgeHold, clip: MoveClip, tuning: LedgeTuning, push: Float): ClipMove {
        val path = clip.placed(hold.feet(tuning), hold.yaw)
        val release = clip.window(MoveClips.LAND)?.start ?: (clip.duration * DROP_RELEASE)
        val before = (release - SLOPE_DT).coerceAtLeast(0f)
        val exit = MotionWarp.sample(path, release).position.sub(MotionWarp.sample(path, before).position)
            .div((release - before).coerceAtLeast(1e-4f))
            .fma(push, hold.normal)
        return ClipMove(path, clip.duration, exit, release.coerceIn(0f, clip.duration))
    }

    fun find(
        feet: Vector3f, forward: Vector3f, tuning: ClimbTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): ClimbHold? {
        val f = Vector3f(forward).setComponent(1, 0f)
        if (f.lengthSquared() < 1e-8f) return null
        f.normalize()
        val from = Vector3f(feet).add(0f, tuning.climbProbeHeight, 0f)
        val hit = queries.raycast(from, Vector3f(from).fma(tuning.climbReach, f), layerMask, exclude) ?: return null
        val climbable = climbableOf(hit.gameObject) ?: return null
        if (abs(hit.normal.y) >= WALL_MAX_UP) return null
        val hold = holdAt(climbable.kind, hit, feet.y, tuning)
        return hold.takeIf { -it.normal.dot(f) >= MIN_FACING }
    }

    /** In front of the face that a level ray [ClimbTuning.climbProbeHeight] over the feet, at the height [y], hit. */
    internal fun holdAt(kind: ClimbKind, hit: PhysicsHit, y: Float, tuning: ClimbTuning): ClimbHold {
        val normal = Vector3f(hit.normal).setComponent(1, 0f)
        val slope = if (kind == ClimbKind.POLE) 0f else hit.normal.y / normal.length()
        normal.normalize()
        val feet = Vector3f(hit.point).fma(tuning.wallGap + slope * tuning.climbProbeHeight, normal).setComponent(1, y)
        return ClimbHold(kind, normal, feet, hit.gameObject, slope)
    }

    /** [hold] in front of the middle of its pole. */
    fun ontoPole(hold: ClimbHold, tuning: ClimbTuning, probe: Probe): ClimbHold {
        val face = Vector3f(hold.feet).fma(-tuning.wallGap, hold.normal).add(0f, tuning.climbProbeHeight, 0f)
        fun surface(outside: Vector3f, inside: Vector3f) =
            probe.ray(outside, inside)?.takeIf { it.gameObject === hold.obstacle }?.point
        val back = surface(Vector3f(face).fma(-MAX_POLE, hold.normal), face)
        val depth = back?.let { face.distance(it) / 2f } ?: DEFAULT_POLE
        val axis = Vector3f(face).fma(-depth, hold.normal)
        val right = surface(Vector3f(axis).fma(MAX_POLE, hold.right), axis)
        val left = surface(Vector3f(axis).fma(-MAX_POLE, hold.right), axis)
        var halfWidth = depth
        if (right != null && left != null) {
            axis.set(right).add(left).mul(0.5f)
            halfWidth = right.distance(left) / 2f
        }
        val feet = axis.fma(depth + tuning.wallGap, hold.normal).setComponent(1, hold.feet.y)
        return ClimbHold(hold.kind, hold.normal, feet, hold.obstacle)
            .also { it.pole = PoleMotion(PoleSection(depth, halfWidth)) }
    }

    fun wallAt(
        hold: ClimbHold, feet: Vector3f, height: Float, tuning: ClimbTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Boolean {
        val from = Vector3f(feet).add(0f, height, 0f)
        val reach = tuning.wallGap + hold.slope * height + WALL_PROBE
        val hit = queries.raycast(from, Vector3f(from).fma(-reach, hold.normal), layerMask, exclude)
        return hit != null && climbableOf(hit.gameObject) != null
    }

    /** The face line at the height of the top just behind it; null when there is no flat top within reach. */
    fun topEdge(
        hold: ClimbHold, feet: Vector3f, tuning: ClimbTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Vector3f? {
        fun face(height: Float) = Vector3f(feet).fma(-tuning.wallGap - hold.slope * height, hold.normal)
        val over = face(tuning.handHeight).fma(-TOP_INSET, hold.normal)
        val hit = queries.raycast(
            Vector3f(over.x, feet.y + tuning.handHeight + TOP_ABOVE, over.z), Vector3f(over.x, feet.y + TOP_BELOW, over.z), layerMask, exclude,
        ) ?: return null
        if (hit.normal.y < MIN_TOP_UP) return null
        return face(hit.point.y - feet.y).setComponent(1, hit.point.y)
    }

    fun groundUnder(feet: Vector3f, below: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Vector3f? {
        val hit = queries.raycast(Vector3f(feet).add(0f, GROUND_ABOVE, 0f), Vector3f(feet).sub(0f, below, 0f), layerMask, exclude) ?: return null
        return if (hit.normal.y >= MIN_GROUND_UP) Vector3f(hit.point) else null
    }

    fun holdAtTop(
        hold: ClimbHold, edge: Vector3f, feet: Vector3f, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): LedgeHold {
        val right = hold.right
        val toRight = LedgePlanner.edgeLength(edge, hold.normal, right, queries, layerMask, exclude)
        val toLeft = LedgePlanner.edgeLength(edge, hold.normal, Vector3f(right).negate(), queries, layerMask, exclude)
        return LedgeHold(Vector3f(edge), Vector3f(hold.normal), right, -toLeft, toRight, edge.y - feet.y, hold.obstacle)
    }

    /** Probed square to the wall; off where the wall is not there. */
    fun goals(hold: ClimbHold, tuning: ClimbTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): List<TraversalGoal> {
        val right = hold.right
        val probe = WallProbe(hold.normal, tuning.wallGap + WALL_PROBE, queries, layerMask, exclude)
        fun onWall(name: String, side: Float, height: Float) =
            probe.goal(name, hold.up(height).fma(side, right), CONTACT_GAP, 1f)
        return listOf(
            onWall(TraversalGoals.LEFT_HAND, -tuning.handSpread, tuning.handHeight),
            onWall(TraversalGoals.RIGHT_HAND, tuning.handSpread, tuning.handHeight),
            onWall(TraversalGoals.LEFT_FOOT, -tuning.footSpread, tuning.footHeight),
            onWall(TraversalGoals.RIGHT_FOOT, tuning.footSpread, tuning.footHeight),
        )
    }

    /**
     * Each hand and foot holds the wall where the clip puts it: once it is still, it goes onto the wall there and keeps
     * that place until the clip moves it on. [limbs] are the clip's own places in the world, by goal name.
     */
    fun grips(hold: ClimbHold, limbs: Map<String, Vector3f>, dt: Float, wall: WallProbe): List<TraversalGoal> =
        limbs.map { (name, at) ->
            val grip = hold.grips.getOrPut(name) { LimbGrip(at) }
            grip.update(at, dt) { place ->
                val goal = wall.goal(name, Vector3f(place).fma(GRIP_PULL, hold.normal), CONTACT_GAP, 1f)
                goal.position.takeIf { goal.weight > 0f }
            }
            TraversalGoal(name, Vector3f(grip.place), grip.weight)
        }

    /** Finds the wall for [grips]. */
    fun gripProbe(hold: ClimbHold, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?) =
        WallProbe(hold.normal, GRIP_PULL + WALL_PROBE, queries, layerMask, exclude)

    private fun reaches(path: List<WarpPoint>, clip: MoveClip, name: String, target: Vector3f): Boolean {
        val w = clip.window(name) ?: return true
        return MotionWarp.sample(path, w.end).position.distance(target) <= REACH_TOLERANCE
    }

    /** The clip's hips settle as it stands up, which would sink the feet into the top they landed on. */
    fun pinAfterWindows(path: List<WarpPoint>, clip: MoveClip, height: Float? = null): List<WarpPoint> {
        val end = clip.windows.maxOfOrNull { it.end } ?: return path
        val y = height ?: MotionWarp.sample(path, end).position.y
        return path.map { p -> if (p.time > end) WarpPoint(p.time, Vector3f(p.position.x, y, p.position.z), p.yaw) else p }
    }

    internal fun climbableOf(go: GameObject?): ClimbableComponent? =
        go?.getComponent<ClimbableComponent>()?.takeIf { it.enabled }

    const val DROP_RELEASE = 0.3f

    /** Metres: a miss this large means the warp limits cut the path short. */
    private const val REACH_TOLERANCE = 0.03f
    private const val FACE_PROBE = 0.1f
    /** Else it is a flight of stairs. */
    private const val STEP_TOLERANCE = 0.05f
    /** |normal.y| below this is a wall. */
    private const val WALL_MAX_UP = 0.3f
    /** Cosine of 60°. */
    private const val MIN_FACING = 0.5f
    private const val WALL_PROBE = 0.3f

    /** Metres: the sides of a thicker pole are not found, and it is held as one of [DEFAULT_POLE]. */
    private const val MAX_POLE = 0.5f
    private const val DEFAULT_POLE = 0.05f
    private const val CONTACT_GAP = 0.05f

    /** The wall is looked for from this far in front of the hand, which may be behind the face in the clip. */
    private const val GRIP_PULL = 0.4f
    private const val TOP_INSET = 0.05f
    private const val TOP_ABOVE = 0.4f
    private const val TOP_BELOW = 0.3f
    private const val MIN_TOP_UP = 0.8f
    private const val GROUND_ABOVE = 0.05f
    private const val MIN_GROUND_UP = 0.7f
    private const val SLOPE_DT = 0.05f
}

/** One hand or foot on the wall. */
internal class LimbGrip(at: Vector3f) {
    /** Where it holds, or last held. */
    val place = Vector3f(at)

    var weight = 0f
        private set
    private var holds = false
    private val last = Vector3f(at)

    fun carry(carrier: HoldCarrier) {
        carrier.carry(place)
        carrier.carry(last)
    }

    /** [onWall] is the wall point for a place, null when there is no wall. */
    fun update(at: Vector3f, dt: Float, onWall: (Vector3f) -> Vector3f?) {
        val moved = at.distance(last)
        last.set(at)
        if (holds) {
            holds = moved <= REACH_SPEED * dt && at.distance(place) <= MAX_DRIFT
        } else if (moved <= STILL_SPEED * dt) {
            onWall(at)?.let {
                place.set(it)
                holds = true
            }
        }
        val step = dt / GRIP_SECONDS
        weight = (if (holds) weight + step else weight - step).coerceIn(0f, 1f)
    }

    private companion object {
        /** m/s: slower than this, a hand of the clip goes onto the wall. */
        const val STILL_SPEED = 0.6f

        /** m/s: faster than this, it reaches for the next hold; between the two it drifts, and keeps its place. */
        const val REACH_SPEED = 1.2f

        /** Metres from its place, the clip's gap to the wall included. */
        const val MAX_DRIFT = 0.35f
        const val GRIP_SECONDS = 0.15f
    }
}
