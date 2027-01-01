package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeSearch
import com.pafoid.skate.engine.physics3d.PhysicsHit
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.sign

/** Hopping from the ledge he hangs on to another one, in metres. */
@Serializable
data class HopTuning(
    /** How much higher the next ledge may be. */
    @field:Range(min = 0.0) var up: Float = 1.8f,
    /** The widest gap to a ledge beside his. */
    @field:Range(min = 0.0) var beside: Float = 1.5f,
    /** How much higher or lower a ledge beside his may be. */
    @field:Range(min = 0.0) var level: Float = 0.3f,
)

enum class HopWay(internal val pose: String, internal val fallback: MoveClip) {
    UP(TraversalComponent.HOP_UP, MoveClips.hop("hop_up", up = 1.8f)),
    RIGHT(TraversalComponent.HOP_RIGHT, MoveClips.hop("hop_beside_right", side = -1.2f)),
    LEFT(TraversalComponent.HOP_LEFT, MoveClips.hop("hop_beside_left", side = 1.2f)),
}

/** One hop, off the ledge [from]. */
class Hop internal constructor(
    internal val from: LedgeHold, internal val clip: MoveClip, private val path: MovePath,
    /** Where each hand lies off its place on the old edge: a shimmy moves them. By goal name. */
    private val handsOff: Map<String, Vector3f> = emptyMap(),
) {
    private val off = clip.mark(MoveClips.OFF) ?: MoveClips.HOP_OFF
    private val catch = clip.mark(MoveClips.CATCH) ?: MoveClips.HOP_CATCH

    /** Where the pose stands off the body, which is drawn where it was [behind] seconds ago. */
    internal fun hipsOff(time: Float, behind: Float): Vector3f =
        Vector3f(clip.hipsStart).rotateY(from.yaw).add(path.at(time)).sub(path.at((time - behind).coerceAtLeast(0f)))

    /** The hands hold the old edge, then the next one, when the clip's own IK curves say so. */
    internal fun goals(next: LedgeHold, time: Float, tuning: LedgeTuning): List<TraversalGoal> {
        val lets = time < (off + catch) / 2f
        val edge = if (lets) from else next
        val weight = when {
            clip.mark(MoveClips.OFF) != null -> 1f
            lets -> 1f - MotionWarp.progress(off / 2f, off, time)
            else -> MotionWarp.progress(catch - REACH_SECONDS, catch, time)
        }
        val goals = edge.hands(tuning).map { (name, at) -> TraversalGoal(name, at, weight) }
        if (lets) goals.forEach { goal -> handsOff[goal.name]?.let(goal.position::add) }
        return goals
    }

    private companion object {
        const val REACH_SECONDS = 0.05f
    }
}

/** Finds the ledge a hop goes to. Pure over [Probe], so a fake world tests it. */
internal class HopPlanner(private val tuning: HopTuning, private val size: LedgeTuning, private val probe: Probe) {

    fun next(hold: LedgeHold, way: HopWay): LedgeHold? = when (way) {
        HopWay.UP -> above(hold)
        HopWay.RIGHT -> beside(hold, 1f)
        HopWay.LEFT -> beside(hold, -1f)
    }

    /** At his own face or a little behind it: where there is room to stand on his own ledge, he climbs onto that. */
    private fun above(hold: LedgeHold): LedgeHold? {
        if (hold.corner?.turning == true || tuning.up <= MIN_UP) return null
        val feet = hold.feet(size)
        val search = LedgeSearch(
            reach = size.wallGap + MAX_BEHIND, minHeight = hold.drop + MIN_UP,
            maxHeight = hold.drop + tuning.up + ERROR,
        )
        val into = Vector3f(hold.normal).negate()
        val edge = IkProbes(probe.queries).findLedge(feet, into, IkProbes.UP, search, probe.layerMask, probe.exclude)
            ?.takeIf { OverheadPlanner.overheadOf(it.gameObject) == null && faces(hold, it.wallNormal) }
        val next = edge?.let { hangingFrom(hold, PhysicsHit(it.gameObject, it.point, it.wallNormal, 0f)) }
        return next?.takeIf {
            val to = it.feet(size)
            val over = Vector3f(feet).setComponent(1, to.y)
            free(feet, over) && free(over, to)
        }
    }

    /** The nearest one past his own edge's end, as far along as he can hop; also from the first half of a corner. */
    private fun beside(from: LedgeHold, side: Float): LedgeHold? {
        val hold = if (from.corner == null) from else from.corner.edgeBefore(side) ?: return null
        val way = Vector3f(hold.right).mul(side)
        val end = hold.left(side)
        val steps = (tuning.beside / LedgePlanner.EDGE_STEP).toInt() + 2
        val edge = (2..steps).firstNotNullOfOrNull { i ->
            edgeNear(hold.point().fma(end + i * LedgePlanner.EDGE_STEP, way), hold)
        }
        return edge?.let { hangingFrom(hold, it) }?.takeIf {
            val along = Vector3f(it.point()).sub(hold.point()).dot(way)
            val farthest = tuning.beside + 2f * (size.handSpread + LedgePlanner.EDGE_STEP)
            along in MIN_ASIDE..farthest && free(from.feet(size), it.feet(size))
        }
    }

    /** The edge in front of or behind [at], [HopTuning.level] up or down; null under a wall that goes on. */
    private fun edgeNear(at: Vector3f, hold: LedgeHold): PhysicsHit? {
        val reach = tuning.level + ERROR
        fun front(height: Float) = Vector3f(at).fma(FRONT, hold.normal).setComponent(1, height)
        fun behind(height: Float) = Vector3f(at).fma(-INSET, hold.normal).setComponent(1, height)
        val goesOn = probe.ray(front(at.y + reach), behind(at.y + reach)) != null
        val top = if (goesOn) null else probe.ray(behind(at.y + reach), behind(at.y - reach))
        val y = top?.takeIf { it.normal.y >= MIN_TOP_UP }?.point?.y ?: return null
        val face = probe.ray(front(y - UNDER), Vector3f(at).fma(-FRONT, hold.normal).setComponent(1, y - UNDER))
            ?.takeIf { faces(hold, it.normal) }
        val covered = probe.ray(behind(y + ERROR), behind(y + CLEARANCE)) != null
        return face?.takeIf { !covered }
            ?.let { PhysicsHit(it.gameObject, Vector3f(it.point).setComponent(1, y), it.normal, 0f) }
    }

    private fun faces(hold: LedgeHold, normal: Vector3f): Boolean {
        val level = Vector3f(normal).setComponent(1, 0f)
        return abs(normal.y) < WALL_MAX_UP && level.normalize().dot(hold.normal) >= SAME_WAY
    }

    private fun hangingFrom(hold: LedgeHold, edge: PhysicsHit): LedgeHold? {
        val reading = TraversalResult(
            TraversalMove.LEDGE, edge.point, edge.normal, hold.drop, size.wallGap, gameObject = edge.gameObject,
        )
        val floor = floorUnder(edge.point, edge.normal)
        val (queries, mask, own) = Triple(probe.queries, probe.layerMask, probe.exclude)
        return LedgePlanner.grab(hold.feet(size), reading, size, queries, mask, own, floor).hold
            ?.takeIf { it.drop >= MIN_DROP }
    }

    /** What is under him there: the ground, or the top of the ledge he comes from where the wall steps back. */
    private fun floorUnder(edge: Vector3f, normal: Vector3f): Float {
        val deep = size.hangDrop + size.minFootClearance
        val floors = listOf(size.wallGap, INSET).mapNotNull { off ->
            val from = Vector3f(edge).fma(off, normal).sub(0f, UNDER, 0f)
            probe.ray(from, Vector3f(from).sub(0f, deep, 0f))?.point?.y
        }
        return floors.maxOrNull() ?: (edge.y - deep)
    }

    private fun free(from: Vector3f, to: Vector3f): Boolean = bodyFree(from, to, size, probe)

    /**
     * [clip] from [hold] to [next]: its own way while a hand holds, and the rest of the way while he flies. Back over a
     * ledge that the next one stands behind he goes last, or his legs would go through it.
     */
    fun path(hold: LedgeHold, next: LedgeHold, clip: MoveClip, way: HopWay): MovePath {
        val from = hold.feet(size)
        val whole = next.feet(size).sub(from).rotateY(-hold.yaw)
        val off = clip.mark(MoveClips.OFF) ?: MoveClips.HOP_OFF
        val catch = clip.mark(MoveClips.CATCH) ?: MoveClips.HOP_CATCH
        fun place(time: Float) = MotionWarp.sample(clip.path, time).position.setComponent(0, clip.side(time))
        val travel = place(clip.duration)
        val held = place(off).add(travel).sub(place(catch))
        val axis = if (way == HopWay.UP) 1 else 0
        val share = Vector3f(1f).setComponent(axis, (HELD_SHARE * whole[axis] / held[axis]).coerceIn(0f, 1f))
        val rest = whole.sub(travel.mul(share), Vector3f())
        val points = clip.path.map { p ->
            val flown = MotionWarp.progress(off, catch, p.time)
            val back = if (way == HopWay.UP) MotionWarp.progress((off + catch) / 2f, catch, p.time) else flown
            val at = place(p.time).mul(share).add(rest.x * flown, rest.y * flown, rest.z * back)
            WarpPoint(p.time, at.rotateY(hold.yaw).add(from), next.yaw)
        }
        return MovePath(points, clip.duration)
    }

    private companion object {
        /** Metres: less than that is a climb up. */
        const val MIN_UP = 0.3f
        const val MIN_ASIDE = 0.1f

        /** At most this much of a short hop is the clip's own way while a hand holds. */
        const val HELD_SHARE = 0.7f

        /** Metres the next edge may stand behind his own. */
        const val MAX_BEHIND = 0.4f

        /** Metres from his hands to his feet: with less room over a floor he would squat, not hang. */
        const val MIN_DROP = 1.25f
        const val ERROR = 0.02f
        const val FRONT = 0.3f
        const val INSET = 0.05f
        const val UNDER = 0.1f
        const val CLEARANCE = 0.25f
        const val MIN_TOP_UP = 0.8f
        const val WALL_MAX_UP = 0.3f

        /** Cosine of 30 degrees. */
        const val SAME_WAY = 0.86f
    }
}

/** The body goes from [from] to [to], both feet, and touches nothing but what it slides off. */
internal fun bodyFree(from: Vector3f, to: Vector3f, size: LedgeTuning, probe: Probe): Boolean {
    val straight = (size.bodyHeight - 2f * size.bodyRadius).coerceAtLeast(0f)
    val shape = ColliderShape.Capsule(size.bodyRadius, straight, 1)
    val lift = Vector3f(0f, size.bodyHeight / 2f + VaultTuning.CHECK_LIFT, 0f)
    val (start, end) = Vector3f(from).add(lift) to Vector3f(to).add(lift)
    val hit = if (start.distance(end) < MIN_WAY) {
        null
    } else {
        probe.queries.shapeCast(shape, start, end, probe.layerMask, probe.exclude)
    }
    return hit == null || hit.normal.dot(Vector3f(end).sub(start)) > 0f
}

/** Metres. */
private const val MIN_WAY = 1e-3f

private fun LedgeHold.hands(tuning: LedgeTuning) =
    mapOf(TraversalGoals.LEFT_HAND to leftHand(tuning), TraversalGoals.RIGHT_HAND to rightHand(tuning))

/** To the ledge the stick points at with a jump press, above or beside. False when there is none in reach. */
internal fun TraversalStep.hop(
    c: TraversalComponent, body: TraversalBody, hold: LedgeHold, way: HopWay, input: TraversalInput,
): Boolean {
    val planner = HopPlanner(c.hop, c.ledgeTuning, probeOf(input))
    val next = planner.next(hold, way) ?: return false
    val clip = clipOf(c, way.pose, way.fallback)
    val feet = hold.feet(c.ledgeTuning)
    val path = planner.path(hold, next, clip, way)
    c.hopping = Hop(hold, clip, path, c.edgeHands.off(hold.hands(c.ledgeTuning)))
    c.hold = next
    c.path = path
    c.keptWay = null
    c.edgeHands.clear()
    c.approach = Approach(
        feet, feet, Vector3f(body.velocity).sub(c.carrier.velocityAt(feet)), MotionMath.wrapAngle(hold.yaw - next.yaw),
    )
    c.state = TraversalState.HOP
    c.pose = way.pose
    c.time = 0f
    return true
}

/** Which way a jump press takes him with the stick [along] the edge, + = right, and [push] into the wall. */
internal fun hopWay(along: Float, push: Float, threshold: Float): HopWay = when {
    abs(along) < threshold || abs(along) <= abs(push) -> HopWay.UP
    sign(along) > 0f -> HopWay.RIGHT
    else -> HopWay.LEFT
}

/** Only the hands hold: the feet and hips go as the clip has them. */
internal fun TraversalComponent.holdHopping(ik: IkSetup) {
    val next = hold ?: return
    TraversalGoals.ALL.forEach(ik::clearGoal)
    hopping?.goals(next, time, ledgeTuning)?.filter { it.weight > 0f }
        ?.forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
}
