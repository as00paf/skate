package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.PhysicsHit
import kotlinx.serialization.Serializable
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs

/** Crouch at an edge takes him down onto it, or onto a ladder or climbing wall under it. */
@Serializable
data class GetDownTuning(
    /** Metres to the edge, at most; 0: he never gets down. */
    @field:Range(min = 0.0) var reach: Float = 0.6f,
    /** Metres down to the next floor, at least. */
    @field:Range(min = 0.5) var minDrop: Float = 1.8f,
    /** m/s: from this speed on he runs off the edge, or slides. */
    @field:Range(min = 0.0) var maxSpeed: Float = 3f,
)

/** One way down: his hands go on [edge], and he ends on it or on the face [climb]. */
class GetDown internal constructor(internal val edge: LedgeHold, internal val climb: ClimbHold?) {
    private val ladder: Boolean get() = climb?.kind == ClimbKind.LADDER
    internal val pose: String get() = if (ladder) TraversalComponent.GET_DOWN_LADDER else ""

    /** A built-in path until the Animator's own clip is there. */
    internal var clip: MoveClip = if (ladder) MoveClips.GET_DOWN_LADDER else MoveClips.GET_DOWN

    /** Radians: how he faces as he starts, off the way down. */
    internal var turn = 0f
        private set

    /** Over the edge from a clip's length behind it. The pose goes as the clip's hips do, and the body with them. */
    internal fun move(size: LedgeTuning): ClipMove {
        val out = MotionMath.wrapAngle(edge.yaw + PI.toFloat())
        val start = edge.point().fma(-START_BEHIND, edge.normal)
        val body = Vector3f(0f, if (ladder) -LADDER_DROP else -HANG_DROP, START_BEHIND + size.wallGap)
        val end = climb?.feet ?: edge.feet(size)
        val rest = Vector3f(end).sub(start).rotateY(-out).sub(body)
        val off = clip.travel.sub(body)
        val hold = clip.mark(MoveClips.HOLD) ?: MoveClips.DOWN_HOLD
        val down = clip.mark(MoveClips.DOWN) ?: MoveClips.DOWN_END
        fun path(offBody: Boolean) = clip.path.map { p ->
            val share = MotionWarp.progress(hold, down, p.time)
            val at = Vector3f(p.position).fma(share, rest)
            if (offBody) at.add(clip.hipsStart) else at.fma(-share, off)
            WarpPoint(p.time, at.rotateY(out).add(start), out)
        }
        return ClipMove(
            path(offBody = false), clip.duration, Vector3f(), hips = path(offBody = true),
            obstacle = climb?.obstacle ?: edge.obstacle,
        )
    }

    /**
     * Seconds of the clip he skips. The clip turns him round to his right from facing the drop; as he faces [yaw], he
     * may have turned part of that way already. What is left of his own turn goes into the body, and comes off as he
     * starts.
     */
    internal fun startsAt(yaw: Float): Float {
        val faces = MotionMath.wrapAngle(yaw - edge.yaw - PI.toFloat())
        val toRight = if (faces > FARTHER_LEFT) faces - 2f * PI.toFloat() else faces
        val time = if (toRight >= 0f) {
            0f
        } else {
            (0..SKIP_STEPS).map { MAX_SKIP * it / SKIP_STEPS }.firstOrNull { clip.heading(it) <= toRight } ?: MAX_SKIP
        }
        turn = toRight - clip.heading(time)
        return time
    }

    /** The left hand, then the right one: on the edge, and then on a rung. */
    internal fun goals(time: Float, size: LedgeTuning): List<TraversalGoal> {
        val curves = clip.mark(MoveClips.HOLD) != null
        val reached = MotionWarp.progress(MoveClips.DOWN_HOLD - HANDS_SECONDS, MoveClips.DOWN_HOLD, time)
        val weight = if (curves) 1f else reached
        fun rung(aside: Float, under: Float) =
            edge.point().fma(aside, edge.right).fma(RUNG_OUT, edge.normal).sub(0f, under, 0f)
        val left = if (ladder && time > LEFT_RUNG) rung(-RUNG_ASIDE, LEFT_UNDER) else edge.leftHand(size)
        val right = if (ladder && time > RIGHT_RUNG) rung(RUNG_ASIDE, RIGHT_UNDER) else edge.rightHand(size)
        return listOf(
            TraversalGoal(TraversalGoals.LEFT_HAND, left, weight),
            TraversalGoal(TraversalGoals.RIGHT_HAND, right, weight),
        )
    }

    private companion object {
        /** Metres: where the clips start and end, from the edge. */
        const val START_BEHIND = 0.35f

        /** Seconds and metres: when a hand goes from the edge to its rung in the clip, and where that is. */
        const val LEFT_RUNG = 0.6f
        const val RIGHT_RUNG = 0.683f
        const val RUNG_ASIDE = 0.15f
        const val RUNG_OUT = 0.01f
        const val LEFT_UNDER = 0.25f
        const val RIGHT_UNDER = 0.45f
        const val HANDS_SECONDS = 0.1f

        /** Seconds: later the clip has its hands on the way to the edge. */
        const val MAX_SKIP = 0.1f
        const val SKIP_STEPS = 15

        /** Radians: from there on it is shorter to turn on to the right. */
        const val FARTHER_LEFT = 2.1f
    }
}

/** Metres from the edge to his feet as the clips end. */
private const val HANG_DROP = 2f
private const val LADDER_DROP = 1.84f

/** Finds the way down from a floor. Pure over [Probe], so a fake world tests it. */
internal class GetDownPlanner(
    private val tuning: GetDownTuning, private val size: LedgeTuning, private val climb: ClimbTuning,
    private val probe: Probe,
) {
    /** What he faces comes first. [ledges] and [climbs]: what he may hold. */
    fun find(feet: Vector3f, forward: Vector3f, ledges: Boolean, climbs: Boolean): GetDown? {
        val ahead = Vector3f(forward).setComponent(1, 0f)
        if (tuning.reach <= 0f || ahead.lengthSquared() == 0f) return null
        ahead.normalize()
        return TURNS.firstNotNullOfOrNull { turn ->
            edgeTowards(feet, Vector3f(ahead).rotateY(turn))?.let { down(feet, it, ledges, climbs) }
        }
    }

    /** The edge of his own floor that way, with nothing to stand on under it. */
    private fun edgeTowards(feet: Vector3f, way: Vector3f): PhysicsHit? {
        val out = Vector3f(feet).fma(tuning.reach, way).sub(0f, UNDER, 0f)
        val face = if (drop(out) < tuning.minDrop - UNDER) {
            null
        } else {
            probe.ray(out, Vector3f(out).fma(-tuning.reach - BEHIND, way))
        }
        val normal = face?.takeIf { abs(it.normal.y) < WALL_MAX_UP }
            ?.let { Vector3f(it.normal).setComponent(1, 0f).normalize() }?.takeIf { it.dot(way) >= MIN_SQUARE }
        if (face == null || normal == null) return null
        val over = Vector3f(face.point).fma(-INSET, normal)
        val top = probe.ray(over.setComponent(1, feet.y + ABOVE), Vector3f(over).sub(0f, ABOVE + LEVEL, 0f))
            ?.takeIf { it.normal.y >= MIN_TOP_UP && abs(it.point.y - feet.y) <= LEVEL }
        return top?.let { PhysicsHit(face.gameObject, Vector3f(face.point).setComponent(1, it.point.y), normal, 0f) }
            ?.takeIf { drop(Vector3f(it.point).fma(size.wallGap, normal)) >= tuning.minDrop }
    }

    /** Metres of air under [at]. */
    private fun drop(at: Vector3f): Float =
        probe.ray(at, Vector3f(at).sub(0f, DEEP, 0f))?.let { at.y - it.point.y } ?: DEEP

    private fun down(feet: Vector3f, edge: PhysicsHit, ledges: Boolean, climbs: Boolean): GetDown? {
        val floor = edge.point.y - drop(Vector3f(edge.point).fma(size.wallGap, edge.normal))
        val face = if (climbs) faceUnder(edge, floor) else null
        val found = when {
            face != null -> GetDown(handsOver(edge, face), face)
            ledges -> hangingFrom(feet, edge, floor)?.let { GetDown(it, null) }
            else -> null
        }
        return found?.takeIf {
            val end = face?.feet ?: it.edge.feet(size)
            val over = Vector3f(end).setComponent(1, maxOf(feet.y, edge.point.y))
            bodyFree(Vector3f(feet).setComponent(1, over.y), over, size, probe) && bodyFree(over, end, size, probe)
        }
    }

    private fun hangingFrom(feet: Vector3f, edge: PhysicsHit, floor: Float): LedgeHold? {
        val reading = TraversalResult(
            TraversalMove.LEDGE, edge.point, edge.normal, size.hangDrop, size.wallGap, gameObject = edge.gameObject,
        )
        val (queries, mask, own) = Triple(probe.queries, probe.layerMask, probe.exclude)
        return LedgePlanner.grab(feet, reading, size, queries, mask, own, floor).hold
    }

    /** A ladder or climbing wall under the edge, a little to the side too. */
    private fun faceUnder(edge: PhysicsHit, floor: Float): ClimbHold? {
        val right = LedgePlanner.rightOf(Vector3f(edge.normal).negate())
        val height = edge.point.y - LADDER_DROP
        return SIDES.firstNotNullOfOrNull { side ->
            val at = Vector3f(edge.point).fma(side, right).setComponent(1, height + climb.climbProbeHeight)
            val hit = probe.ray(Vector3f(at).fma(OUTSIDE, edge.normal), Vector3f(at).fma(-INSIDE, edge.normal))
            val kind = ClimbPlanner.climbableOf(hit?.gameObject)?.kind?.takeIf { it in KINDS }
            val hold = if (hit == null || kind == null) null else ClimbPlanner.holdAt(kind, hit, height, climb)
            hold?.takeIf { it.normal.dot(edge.normal) >= SAME_WAY }
        }?.let { ontoFace(it, climb, probe) }?.also {
            val feet = if (it.kind == ClimbKind.LADDER) height else edge.point.y - HANG_DROP
            it.feet.set(it.up(maxOf(feet, floor + size.minFootClearance) - height))
        }
    }

    private fun handsOver(edge: PhysicsHit, face: ClimbHold): LedgeHold {
        val right = LedgePlanner.rightOf(Vector3f(edge.normal).negate())
        val aside = Vector3f(face.feet).sub(edge.point).dot(right)
        val at = Vector3f(edge.point).fma(aside, right)
        return LedgeHold(at, Vector3f(edge.normal), right, -1f, 1f, at.y - face.feet.y, face.obstacle)
    }

    private companion object {
        val TURNS = listOf(0, 45, -45, 90, -90, 135, -135, 180).map { it * PI.toFloat() / 180f }
        val KINDS = setOf(ClimbKind.LADDER, ClimbKind.WALL)

        /** Metres. */
        val SIDES = listOf(0f, 0.3f, -0.3f)
        const val UNDER = 0.1f
        const val BEHIND = 0.1f
        const val INSET = 0.05f
        const val ABOVE = 0.3f

        /** How much higher or lower than his feet the edge may be. */
        const val LEVEL = 0.15f
        const val DEEP = 2.5f
        const val OUTSIDE = 0.5f
        const val INSIDE = 0.3f
        const val MIN_TOP_UP = 0.8f
        const val WALL_MAX_UP = 0.3f

        /** Cosines of 53 and 30 degrees. */
        const val MIN_SQUARE = 0.6f
        const val SAME_WAY = 0.86f
    }
}

/** On a fresh crouch press at an edge, standing or walking. */
internal fun TraversalStep.startGetDown(c: TraversalComponent, body: TraversalBody, input: TraversalInput): Boolean {
    val down = if (!c.presses.crouched || input.speed >= c.getDown.maxSpeed) {
        null
    } else {
        GetDownPlanner(c.getDown, c.ledgeTuning, c.climbTuning, probeOf(input))
            .find(body.feet, input.forward, c.ledge, c.climb)
    }
    if (down == null) return false
    down.clip = clipOf(c, down.pose.ifEmpty { TraversalState.GET_DOWN.name }, down.clip)
    val move = down.move(c.ledgeTuning)
    c.descent = down
    c.move = move
    c.state = TraversalState.GET_DOWN
    c.pose = down.pose
    c.time = down.startsAt(MotionMath.yawOfDirection(input.forward))
    c.behindCorner = true
    c.heldKeys = HeldKeys(crouch = true, stick = Vector2f(input.stick))
    c.bodyTurned = -down.clip.heading(c.time)
    body.kinematic = true
    body.face(move.yaw + down.turn)
    return true
}

internal fun TraversalStep.gettingDown(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val move = c.move
    val down = c.descent
    if (move == null || down == null) return finish(c, body, null, null)
    c.time = (c.time + dt).coerceAtMost(move.duration)
    moveTo(c, body, move.at(c.time), dt)
    if (c.time >= move.duration) arrive(c, body, down, input, dt)
    return TraversalEvent.MOVING
}

/** The clip turned him round in the hips: now the body does, and he holds on. */
private fun TraversalStep.arrive(
    c: TraversalComponent, body: TraversalBody, down: GetDown, input: TraversalInput, dt: Float,
) {
    c.bodyTurned = PI.toFloat()
    c.descent = null
    c.move = null
    c.approach = null
    c.pose = ""
    c.time = 0f
    val push = -input.move.dot(down.edge.normal)
    if (push <= -c.ledgeTuning.stickThreshold) c.heldKeys = HeldKeys(crouch = false, stick = Vector2f(input.stick))
    c.climbHold = down.climb
    c.state = when (down.climb?.kind) {
        null -> TraversalState.HANG
        ClimbKind.LADDER -> TraversalState.LADDER
        else -> TraversalState.WALL_CLIMB
    }
    if (down.climb == null) {
        c.hold = down.edge
        brace(c, down.edge, input)
        val early = c.presses.recall(input)
        if (early != input) hanging(c, body, early, dt)
    }
    body.face(down.edge.yaw)
}

/** Only the hands hold: the feet and hips go as the clip has them. */
internal fun TraversalComponent.holdGettingDown(ik: IkSetup) {
    TraversalGoals.ALL.forEach(ik::clearGoal)
    descent?.goals(time, ledgeTuning)?.filter { it.weight > 0f }
        ?.forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
}

/** What he held as he got down: it does nothing until he lets go of it, or he would let go of the edge at once. */
internal class HeldKeys(private var crouch: Boolean, private val stick: Vector2f) {

    /** [input] without them; null once nothing is held any more. */
    fun without(input: TraversalInput, threshold: Float): TraversalInput? {
        val length = input.stick.length()
        val same = length * stick.length() > 0f && input.stick.dot(stick) >= STICK_TURNED * length * stick.length()
        if (!same || length < threshold) stick.zero()
        crouch = crouch && input.dropPressed
        val pushed = stick.lengthSquared() > 0f
        return when {
            !crouch && !pushed -> null
            !pushed -> input.copy(dropPressed = false)
            else -> input.copy(
                move = Vector3f(), stick = Vector2f(), dropPressed = input.dropPressed && !crouch,
            )
        }
    }

    private companion object {
        /** Cosine of 60 degrees. */
        const val STICK_TURNED = 0.5f
    }
}
