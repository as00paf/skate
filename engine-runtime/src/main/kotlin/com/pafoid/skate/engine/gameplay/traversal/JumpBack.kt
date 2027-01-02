package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.MotionMath
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** Jumping back off a ledge, a wall or a ladder. */
@Serializable
data class JumpBackTuning(
    /** m/s away from the wall. */
    @field:Range(min = 0.0) var speed: Float = 4f,
    /** m/s. */
    @field:Range(min = 0.0) var up: Float = 3.5f,
    /** Metres behind him that must be free. */
    @field:Range(min = 0.0) var room: Float = 0.6f,
    /** Seconds after he catches a wall or a ladder in which a jump press does nothing. */
    @field:Range(min = 0.0, max = 2.0) var grace: Float = 0.25f,
)

/** One jump back, from the push until he lands or catches something. */
class JumpBack(val clip: MoveClip, private val push: ClipMove) {
    /** Horizontal, from when he is off the wall. */
    val away = Vector3f()

    /** Radians: how he faced the wall. */
    var wallYaw = 0f
        internal set

    /** He had only just started to let go: the push starts from the hang, and the drop shows no more. */
    internal var insteadOfDrop = false

    /** Fastest fall, in m/s. */
    var fall = 0f
        internal set

    /** How far off the push's path the body was, by the push's own time: it has to get up to speed first. */
    private val beside = ArrayList<WarpPoint>()

    internal fun placed(time: Float, feet: Vector3f) {
        beside += WarpPoint(time, Vector3f(feet).sub(push.at(time)))
    }

    /** The way he is seen to face, hips and all. */
    fun yaw(time: Float): Float = wallYaw + (if (clip.turns) clip else MoveClips.JUMP_BACK).heading(time)

    /**
     * Where the pose stands off the body: the clip's hips start off their rest, and are back there as it ends. The body
     * is drawn where it was [behind] seconds ago, and his feet would push from inside the wall.
     */
    internal fun hipsOff(time: Float, behind: Float): Vector3f {
        val off = clip.mark(MoveClips.OFF) ?: MoveClips.JUMP_BACK_OFF
        val start = Vector3f(clip.hipsStart).mul(1f - MotionWarp.progress(off, clip.duration, time)).rotateY(wallYaw)
        val pushed = time.coerceAtMost(push.release)
        val drawn = (pushed - behind).coerceAtLeast(0f)
        val late = push.at(pushed).sub(push.at(drawn))
        beside.lastOrNull { it.time <= drawn }?.let { late.sub(it.position) }
        return start.fma(1f - MotionWarp.progress(off, off + CAUGHT_UP_SECONDS, time), late)
    }

    /** On top of the clip's IK curves; a clip without them only stands in, and lets go until he is off. */
    internal fun handHold(time: Float): Float {
        val off = clip.mark(MoveClips.OFF)
        return when {
            off != null -> if (time < off) 1f else 0f
            else -> 1f - MotionWarp.progress(MoveClips.JUMP_BACK_OFF / 2f, MoveClips.JUMP_BACK_OFF, time)
        }
    }

    /** A clip that turns him does it in the hips, and the body turns only as it ends. */
    fun bodyYaw(time: Float): Float = if (clip.turns) wallYaw else yaw(time)

    private companion object {
        /** Seconds after the push in which the pose and the body come together again. */
        const val CAUGHT_UP_SECONDS = 0.3f
    }
}

/** Pure over [Probe], so a fake world tests it. */
object JumpBackPlanner {

    /** Whether the body can go [JumpBackTuning.room] along [away]. */
    fun free(feet: Vector3f, away: Vector3f, tuning: JumpBackTuning, size: LedgeTuning, probe: Probe): Boolean {
        return bodyFree(feet, Vector3f(feet).fma(tuning.room, away), size, probe)
    }

    /** [clip]'s push from [feet], as strong as it takes to leave at the tuning's speed. */
    fun push(feet: Vector3f, normal: Vector3f, clip: MoveClip, tuning: JumpBackTuning): ClipMove {
        val off = clip.mark(MoveClips.OFF) ?: MoveClips.JUMP_BACK_OFF.coerceAtMost(clip.duration)
        val own = clip.at(off + SLOPE_SECONDS).sub(clip.at(off)).div(SLOPE_SECONDS)
        val away = if (own.z < -MIN_SPEED) tuning.speed / -own.z else 1f
        val up = if (own.y > MIN_SPEED) tuning.up / own.y else 1f
        val yaw = MotionMath.yawOfDirection(Vector3f(normal).negate())
        val path = clip.path.map { p ->
            val at = Vector3f(0f, p.position.y * up, p.position.z * away).rotateY(yaw).add(feet)
            WarpPoint(p.time, at, yaw)
        }
        return ClipMove(path, clip.duration, Vector3f(normal).mul(tuning.speed).add(0f, tuning.up, 0f), off)
    }

    private const val SLOPE_SECONDS = 1f / 60f

    /** m/s: a clip that goes slower at the end of its push plays as authored. */
    private const val MIN_SPEED = 0.5f
}

/** Off the ledge, wall or ladder he holds. False: something is close behind him, and he stays. */
internal fun TraversalStep.jumpBack(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): Boolean {
    val normal = c.hold?.normal ?: c.climbHold?.normal
    val feet = Vector3f(c.placedFeet ?: body.feet)
    val free = normal != null && JumpBackPlanner.free(feet, normal, c.jumpBack, c.ledgeTuning, probeOf(input))
    if (normal != null && free) {
        pushOff(c, body, input, feet, normal)
    } else {
        c.refuse(TraversalState.JUMP_BACK, MoveRefusalReason.BLOCKED, input)
    }
    if (free) jumpingBack(c, body, input, dt)
    return free
}

private fun TraversalStep.pushOff(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, feet: Vector3f, normal: Vector3f,
) {
    val clip = clipOf(c, TraversalState.JUMP_BACK.name, MoveClips.JUMP_BACK)
    val move = JumpBackPlanner.push(feet, normal, clip, c.jumpBack)
    c.jump = JumpBack(clip, move).also {
        it.wallYaw = move.yaw
        it.insteadOfDrop = c.state == TraversalState.DROP && c.time <= JUST_LET_GO
    }
    c.move = move
    c.path = null
    c.approach = Approach(feet, feet, Vector3f(body.velocity).sub(c.carrier.velocityAt(feet)))
    c.heldStick = Vector3f(input.move).takeIf { towards(input, normal, c) }?.normalize()
    c.state = TraversalState.JUMP_BACK
    c.pose = ""
    c.time = 0f
    c.presses.clear()
}

/** Held by the push; then he flies, and the turn goes on until he lands, catches something or the clip is over. */
internal fun TraversalStep.jumpingBack(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val jump = c.jump
    val move = c.move
    return when {
        jump == null -> finish(c, body, null, null)
        move == null -> flying(c, jump, body, input, dt)
        else -> pushing(c, jump, move, body, dt)
    }
}

private fun TraversalStep.pushing(
    c: TraversalComponent, jump: JumpBack, move: ClipMove, body: TraversalBody, dt: Float,
): TraversalEvent {
    val left = move.release - c.time
    c.time += dt
    jump.wallYaw = move.yaw
    if (dt < left) {
        moveTo(c, body, move.at(c.time), dt)
        jump.placed(c.time, body.feet)
    } else {
        jump.away.set(move.exit).setComponent(1, 0f)
        if (jump.away.lengthSquared() > 0f) jump.away.normalize()
        release(c, body, move.at(move.release), move.exit, left)
        c.sensor?.reset()
    }
    body.face(jump.bodyYaw(c.time))
    return TraversalEvent.MOVING
}

private fun TraversalStep.flying(
    c: TraversalComponent, jump: JumpBack, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val velocity = body.velocity
    jump.fall = maxOf(jump.fall, -velocity.y)
    val lands = input.grounded && velocity.y < RISING
    val ahead = input.copy(forward = Vector3f(jump.away), grounded = false, speed = MotionMath.flatLength(velocity))
    val caught = if (lands || jump.away.lengthSquared() == 0f) TraversalEvent.NONE else starting(c, body, ahead, dt)
    if (caught == TraversalEvent.NONE || caught == TraversalEvent.REFUSED) {
        c.time += dt
        val ends = lands || c.time >= jump.clip.duration
        body.face(if (ends) jump.yaw(jump.clip.duration) else jump.bodyYaw(c.time))
        return if (ends) finish(c, body, null, null) else TraversalEvent.MOVING
    }
    return if (caught == TraversalEvent.STARTED) TraversalEvent.MOVING else caught
}

/**
 * Where the hands hold during the push. The clip has them on an edge, and its own IK curves let go of it. On a wall or
 * a ladder they come up from their grips to where that edge would be, as the clip's hands do.
 */
private fun TraversalComponent.pushingHands(weight: Float): List<TraversalGoal> {
    val climb = climbHold
    val edge = hold?.point()
        ?: climb?.let { it.face(ledgeTuning.wallGap).add(0f, ledgeTuning.hangDrop, 0f) }
    val right = hold?.right ?: climb?.right
    val normal = hold?.normal ?: climb?.normal
    if (edge == null || right == null || normal == null) return emptyList()
    edge.add(ledgeTuning.palm(normal))
    val moved = MotionWarp.progress(0f, HANDS_UP_SECONDS, time)
    val sides = mapOf(TraversalGoals.LEFT_HAND to -1f, TraversalGoals.RIGHT_HAND to 1f)
    return sides.map { (name, side) ->
        val push = TraversalGoal(name, Vector3f(edge).fma(side * ledgeTuning.handSpread, right), weight)
        val grip = if (hold == null) grips.firstOrNull { it.name == name } else null
        grip?.toward(push, moved) ?: push
    }
}

/** Radians the body turned at once as [jump] ended, which the clip had done in the hips. */
internal fun TraversalComponent.turnedAfter(jump: JumpBack): Float {
    val faces = facing?.takeIf { active }?.plus(approach?.turn ?: 0f) ?: jump.yaw(jump.clip.duration)
    return if (jump.clip.turns) MotionMath.wrapAngle(faces - jump.wallYaw) else 0f
}

/** True in a move whose clip has the hands: then nothing else holds. */
internal fun TraversalComponent.holdFlying(ik: IkSetup): Boolean {
    when (state) {
        TraversalState.JUMP_BACK -> holdPushing(ik)
        TraversalState.HOP -> holdHopping(ik)
        TraversalState.GET_DOWN -> holdGettingDown(ik)
        else -> return false
    }
    return true
}

/** Nothing else is held: the feet and hips go as the clip has them. */
private fun TraversalComponent.holdPushing(ik: IkSetup) {
    TraversalGoals.ALL.forEach(ik::clearGoal)
    val weight = jump?.handHold(time) ?: 0f
    if (weight > 0f) pushingHands(weight).forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
}

/** Out of a jump back he falls at his own speed, or lands from it, and runs on. */
internal fun LocomotionComponent.fliesOn(velocity: Vector3f, jump: JumpBack) {
    speed = MotionMath.flatLength(velocity)
    heading.set(jump.away)
    fallSpeed = jump.fall
    launched = false
    if (state == LocomotionState.AIR) return
    state = LocomotionState.AIR
    stateTime = 0f
}

/** m/s. */
private const val RISING = 0.5f

/** Seconds: until then the drop looks like the hang. */
private const val JUST_LET_GO = 0.1f

private const val HANDS_UP_SECONDS = 0.1f
