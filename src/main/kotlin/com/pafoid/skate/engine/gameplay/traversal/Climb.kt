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
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs

/** How step-ups, wall runs and climbing (walls, ladders) move the body (GPL-61). Lengths in metres, speeds in m/s. */
@Serializable
data class ClimbTuning(
    /** Lowest step the character steps up onto with the step-up move (lower ones it walks over). */
    @field:Range(min = 0.0) var stepUpMinHeight: Float = 0.25f,
    /** Fastest walk that steps up; running, the character keeps its pace (the controller climbs the step). */
    @field:Range(min = 0.0) var stepUpMaxSpeed: Float = 3f,
    /** How far onto the step the feet land. */
    @field:Range(min = 0.05) var stepInset: Float = 0.3f,
    /** Speed (m/s) from which a jump at a ledge runs up the wall onto its top, instead of grabbing it. */
    @field:Range(min = 0.0) var wallRunSpeed: Float = 4f,
    /** Lowest ledge run up; lower ones are grabbed. */
    @field:Range(min = 0.0) var wallRunMinHeight: Float = 1.4f,
    /** How far ahead a ledge is run up to (the clip starts about 2.6 m from the wall). */
    @field:Range(min = 0.5) var wallRunReach: Float = 3f,
    /** How far ahead of the feet a climbable wall or ladder is found, and the height of that probe above the feet. */
    @field:Range(min = 0.1) var climbReach: Float = 0.8f,
    @field:Range(min = 0.1) var climbProbeHeight: Float = 1f,
    /** Distance from the wall or ladder to the climbing feet. */
    @field:Range(min = 0.05) var wallGap: Float = 0.3f,
    /** Height of the hands above the climbing feet: when the wall ends below them, the top is reached. */
    @field:Range(min = 0.5) var handHeight: Float = 1.9f,
    /** Half the distance between the hands, and between the feet, on the wall. */
    @field:Range(min = 0.0) var handSpread: Float = 0.25f,
    @field:Range(min = 0.0) var footSpread: Float = 0.15f,
    /** Height of the feet on the wall above the climbing feet's position. */
    @field:Range(min = 0.0) var footHeight: Float = 0.4f,
    /** How far a step-up or a wall run may bend its clip, as a share of each window's movement. */
    @field:Range(min = 0.0, max = 3.0) var maxStretch: Float = 0.75f,
) {
    val limits: WarpLimits get() = WarpLimits(stretch = maxStretch, maxYawDegrees = 180f)
}

/** Why a step-up, a wall run or a climb asked for did not start. */
enum class ClimbRefusal {
    /** The clip could not be bent onto the step or the wall within [ClimbTuning.maxStretch]. */
    WARP,

    /** No room to stand on the top (or on the step). */
    NO_ROOM,
}

/** A wall or ladder being climbed: its [kind], the [normal] of its face (toward the character) and the feet's [feet]. */
class ClimbHold(val kind: ClimbKind, val normal: Vector3f, feet: Vector3f, val obstacle: GameObject?) {
    val feet = Vector3f(feet)

    /** Facing: into the wall. */
    val yaw: Float get() = MotionMath.yawOfDirection(Vector3f(normal).negate())
    val right: Vector3f get() = LedgePlanner.rightOf(Vector3f(normal).negate())
}

/** A move following a path (step-up, wall run, drop): the body leaves at [exit] (m/s) at [release] seconds. */
class ClipMove(val path: List<WarpPoint>, val duration: Float, val exit: Vector3f, val release: Float = duration) {
    fun at(time: Float): Vector3f = MotionWarp.sample(path, time).position
}

/** Step-ups, wall runs, drops and climbing (pure, over [ScenePhysicsQueries], so a fake world tests them). */
object ClimbPlanner {

    class Plan(val move: ClipMove?, val refusal: ClimbRefusal?)

    /**
     * The step-up onto the sensor's STEP [reading] (the tread [TraversalResult.edge], [TraversalResult.height] above
     * the feet): its face is found square ahead, the feet land [ClimbTuning.stepInset] onto the tread, and [clip]'s
     * "top" window bends it there. Null when it is not one step: no face square ahead, or the tread just behind the
     * face or the ground just before it is not where one step puts them (a flight of stairs, which the character
     * walks up).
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
        return Plan(ClipMove(pinAfterWindows(path, clip, target.y), clip.duration, Vector3f(dir).mul(speed.coerceAtLeast(0f))), null)
    }

    /**
     * The run up the wall of [edge] (on the top edge, the wall's [wallNormal] toward the character) onto its top: the
     * feet end [LedgeTuning.climbInset] onto it ("top"), and the "ledge" window puts the body where [clip]'s hands
     * catch the edge, as the clip places it relative to the edge.
     */
    fun wallRun(
        feet: Vector3f, edge: Vector3f, wallNormal: Vector3f, obstacle: GameObject?, clip: MoveClip, tuning: ClimbTuning,
        body: LedgeTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Plan {
        val dir = Vector3f(wallNormal).setComponent(1, 0f)
        if (dir.lengthSquared() < 1e-8f) return Plan(null, ClimbRefusal.WARP)
        dir.normalize().negate()
        val yaw = MotionMath.yawOfDirection(dir)
        val stand = Vector3f(edge).fma(body.climbInset, dir)
        if (LedgePlanner.bodyBlocked(stand, yaw, body, obstacle, queries, layerMask, exclude, ignoreObstacle = false)) {
            return Plan(null, ClimbRefusal.NO_ROOM)
        }
        val targets = HashMap<String, Vector3f>()
        targets[MoveClips.TOP] = stand
        val top = clip.window(MoveClips.TOP)
        val ledge = clip.window(MoveClips.LEDGE)
        if (top != null && ledge != null) {
            // The clip's own edge: where it stands at the end of "top", less the inset; "ledge" keeps its place to it.
            val authoredEdge = clip.at(top.end).sub(0f, 0f, body.climbInset)
            val offset = clip.at(ledge.end).sub(authoredEdge).rotateY(yaw)
            targets[MoveClips.LEDGE] = Vector3f(edge).add(offset)
        }
        val path = clip.warped(feet, yaw, targets, tuning.limits)
        if (targets.keys.any { !reaches(path, clip, it, targets.getValue(it)) }) return Plan(null, ClimbRefusal.WARP)
        return Plan(ClipMove(pinAfterWindows(path, clip, stand.y), clip.duration, Vector3f()), null)
    }

    /**
     * Letting go of [hold]: [clip] played from the hang until the hands leave (the start of its "land" window, else
     * [DROP_RELEASE] of it), then the body falls with the clip's speed there and [push] away from the wall.
     */
    fun drop(hold: LedgeHold, clip: MoveClip, tuning: LedgeTuning, push: Float): ClipMove {
        val path = clip.placed(hold.feet(tuning), hold.yaw)
        val release = clip.window(MoveClips.LAND)?.start ?: (clip.duration * DROP_RELEASE)
        val before = (release - SLOPE_DT).coerceAtLeast(0f)
        val exit = MotionWarp.sample(path, release).position.sub(MotionWarp.sample(path, before).position)
            .div((release - before).coerceAtLeast(1e-4f))
            .fma(push, hold.normal)
        return ClipMove(path, clip.duration, exit, release.coerceIn(0f, clip.duration))
    }

    /** The climbable wall or ladder square ahead of [feet] (facing [forward]), with the feet placed off it; or null. */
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
        val normal = Vector3f(hit.normal).setComponent(1, 0f)
        if (normal.lengthSquared() < 1e-8f || abs(hit.normal.y) >= WALL_MAX_UP) return null
        normal.normalize()
        if (-normal.dot(f) < MIN_FACING) return null
        val at = Vector3f(hit.point).fma(tuning.wallGap, normal)
        at.y = feet.y
        return ClimbHold(climbable.kind, normal, at, hit.gameObject)
    }

    /** True when a climbable surface is in front of [hold] at [height] above [feet]. */
    fun wallAt(
        hold: ClimbHold, feet: Vector3f, height: Float, tuning: ClimbTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Boolean {
        val from = Vector3f(feet).add(0f, height, 0f)
        val hit = queries.raycast(from, Vector3f(from).fma(-(tuning.wallGap + WALL_PROBE), hold.normal), layerMask, exclude)
        return hit != null && climbableOf(hit.gameObject) != null
    }

    /**
     * The top edge over a climb at [feet] once the wall ends below the hands: the point on the wall's face line at the
     * height of the top found just behind the face, or null when there is no flat top within reach.
     */
    fun topEdge(
        hold: ClimbHold, feet: Vector3f, tuning: ClimbTuning,
        queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): Vector3f? {
        val face = Vector3f(feet).fma(-tuning.wallGap, hold.normal)
        val over = Vector3f(face).fma(-TOP_INSET, hold.normal)
        val hit = queries.raycast(
            Vector3f(over.x, feet.y + tuning.handHeight + TOP_ABOVE, over.z), Vector3f(over.x, feet.y + TOP_BELOW, over.z), layerMask, exclude,
        ) ?: return null
        if (hit.normal.y < MIN_TOP_UP) return null
        return face.setComponent(1, hit.point.y)
    }

    /** The ground under [feet] within [below] m (a walkable hit), or null. */
    fun groundUnder(feet: Vector3f, below: Float, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): Vector3f? {
        val hit = queries.raycast(Vector3f(feet).add(0f, GROUND_ABOVE, 0f), Vector3f(feet).sub(0f, below, 0f), layerMask, exclude) ?: return null
        return if (hit.normal.y >= MIN_GROUND_UP) Vector3f(hit.point) else null
    }

    /** The ledge hold at the top [edge] of a climb, for the climb up onto it (the feet [feet] hang under the edge). */
    fun holdAtTop(
        hold: ClimbHold, edge: Vector3f, feet: Vector3f, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?,
    ): LedgeHold {
        val right = hold.right
        val toRight = LedgePlanner.edgeLength(edge, hold.normal, right, queries, layerMask, exclude)
        val toLeft = LedgePlanner.edgeLength(edge, hold.normal, Vector3f(right).negate(), queries, layerMask, exclude)
        return LedgeHold(Vector3f(edge), Vector3f(hold.normal), right, -toLeft, toRight, edge.y - feet.y, hold.obstacle)
    }

    /** The IK goals while climbing: hands and feet on the wall where it is there (probed square to it), else off. */
    fun goals(hold: ClimbHold, tuning: ClimbTuning, queries: ScenePhysicsQueries, layerMask: Int, exclude: IPhysicsBody3D?): List<TraversalGoal> {
        val right = hold.right
        fun onWall(name: String, side: Float, height: Float): TraversalGoal {
            val at = Vector3f(hold.feet).fma(side, right).add(0f, height, 0f)
            val hit = queries.raycast(at, Vector3f(at).fma(-(tuning.wallGap + WALL_PROBE), hold.normal), layerMask, exclude)
                ?: return TraversalGoal(name, at, 0f)
            return TraversalGoal(name, Vector3f(hit.point).fma(CONTACT_GAP, hold.normal), 1f)
        }
        return listOf(
            onWall(TraversalGoals.LEFT_HAND, -tuning.handSpread, tuning.handHeight),
            onWall(TraversalGoals.RIGHT_HAND, tuning.handSpread, tuning.handHeight),
            onWall(TraversalGoals.LEFT_FOOT, -tuning.footSpread, tuning.footHeight),
            onWall(TraversalGoals.RIGHT_FOOT, tuning.footSpread, tuning.footHeight),
        )
    }

    /** Whether [path] ends [clip]'s window [name] on [target]. */
    private fun reaches(path: List<WarpPoint>, clip: MoveClip, name: String, target: Vector3f): Boolean {
        val w = clip.window(name) ?: return true
        return MotionWarp.sample(path, w.end).position.distance(target) <= REACH_TOLERANCE
    }

    /**
     * [path] held at [height] (default: its height where the last window ends) after the last window ends: the clip's
     * hips settle as it stands up, which would sink the feet into the top they landed on.
     */
    fun pinAfterWindows(path: List<WarpPoint>, clip: MoveClip, height: Float? = null): List<WarpPoint> {
        val end = clip.windows.maxOfOrNull { it.end } ?: return path
        val y = height ?: MotionWarp.sample(path, end).position.y
        return path.map { p -> if (p.time > end) WarpPoint(p.time, Vector3f(p.position.x, y, p.position.z), p.yaw) else p }
    }

    private fun climbableOf(go: GameObject?): ClimbableComponent? = go?.getComponent<ClimbableComponent>()?.takeIf { it.enabled }

    /** Share of the drop clip at which the hands leave when it has no "land" window. */
    const val DROP_RELEASE = 0.3f

    /** A warped path that misses a target by more than this was cut short by the warp limits (m). */
    private const val REACH_TOLERANCE = 0.03f
    private const val FACE_PROBE = 0.1f
    /** The tread just behind a step's face is this close to the reading's height (else it is a flight of stairs). */
    private const val STEP_TOLERANCE = 0.05f
    /** A hit steeper than this (|normal.y| below it) is a wall. */
    private const val WALL_MAX_UP = 0.3f
    /** Cosine of the widest angle between the facing and a climbable face (60°). */
    private const val MIN_FACING = 0.5f
    private const val WALL_PROBE = 0.3f
    private const val CONTACT_GAP = 0.05f
    private const val TOP_INSET = 0.05f
    private const val TOP_ABOVE = 0.4f
    private const val TOP_BELOW = 0.3f
    private const val MIN_TOP_UP = 0.8f
    private const val GROUND_ABOVE = 0.05f
    private const val MIN_GROUND_UP = 0.7f
    private const val SLOPE_DT = 0.05f
}
