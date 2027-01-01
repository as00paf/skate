package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ColliderShape
import kotlinx.serialization.Serializable
import org.joml.Vector3f
import kotlin.math.abs

/** Jumping back off a ledge, a wall or a ladder. */
@Serializable
data class JumpBackTuning(
    /** m/s away from the wall. */
    @field:Range(min = 0.0) var speed: Float = 4f,
    /** m/s. */
    @field:Range(min = 0.0) var up: Float = 3.5f,
    /** Metres behind him that must be free. */
    @field:Range(min = 0.0) var room: Float = 0.6f,
)

/** One jump back, from the push until he lands or catches something. */
class JumpBack(val clip: MoveClip) {
    /** Horizontal, from when he is off the wall. */
    val away = Vector3f()

    /** Radians: how he faced the wall. */
    var wallYaw = 0f
        internal set

    /** Fastest fall, in m/s. */
    var fall = 0f
        internal set

    /** The way he is seen to face, hips and all. */
    fun yaw(time: Float): Float = wallYaw + (if (clip.turns) clip else MoveClips.JUMP_BACK).heading(time)

    /** A clip that turns him does it in the hips, and the body turns only as it ends. */
    fun bodyYaw(time: Float): Float = if (clip.turns) wallYaw else yaw(time)
}

/** Pure over [Probe], so a fake world tests it. */
object JumpBackPlanner {

    /** Whether the body can go [JumpBackTuning.room] along [away]. */
    fun free(feet: Vector3f, away: Vector3f, tuning: JumpBackTuning, size: LedgeTuning, probe: Probe): Boolean {
        val shape = ColliderShape.Capsule(size.bodyRadius, (size.bodyHeight - 2f * size.bodyRadius).coerceAtLeast(0f), 1)
        val from = Vector3f(feet).add(0f, size.bodyHeight / 2f + VaultTuning.CHECK_LIFT, 0f)
        val to = Vector3f(from).fma(tuning.room, away)
        val hit = probe.queries.shapeCast(shape, from, to, probe.layerMask, probe.exclude)
        return hit == null || hit.normal.dot(away) > 0f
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

/** What he let go of last: it is not caught again at once, nor is anything flush with it. */
class LeftHold(private val obstacle: Any?, private val point: Vector3f?, private val normal: Vector3f?) {

    fun isPartOf(obstacle: Any?, point: Vector3f?, normal: Vector3f?): Boolean =
        obstacle === this.obstacle || flush(point, normal)

    private fun flush(point: Vector3f?, normal: Vector3f?): Boolean {
        val at = this.point
        val face = this.normal
        if (at == null || face == null || point == null || normal == null) return false
        return normal.dot(face) > SAME_WAY && abs(Vector3f(point).sub(at).dot(face)) < FLUSH
    }

    private companion object {
        const val SAME_WAY = 0.9f

        /** Metres. */
        const val FLUSH = 0.4f
    }
}

/** Remembers what the move is played on as he leaves it. */
internal fun TraversalComponent.lettingGo() {
    val climb = climbHold
    val run = sideRun
    left = when {
        hold != null -> hold?.let { LeftHold(it.obstacle, it.point(), it.normal) }
        climb != null -> LeftHold(climb.obstacle, climb.face(climbTuning), climb.normal)
        run != null -> LeftHold(run.obstacle, run.face, run.normal)
        else -> LeftHold(obstacle, null, null)
    }
    regrabIn = regrabDelay
}

/** Whether it is too early to catch [obstacle] again, which he may have just let go of. */
internal fun TraversalComponent.justLeft(obstacle: Any?, point: Vector3f? = null, normal: Vector3f? = null): Boolean =
    regrabIn > 0f && left?.isPartOf(obstacle, point, normal) != false

internal fun ClimbHold.face(tuning: ClimbTuning): Vector3f = Vector3f(feet).fma(-tuning.wallGap, normal)

/**
 * The stick still points at the wall he jumped back from: until he lets go of it, turns it or stands, it does nothing.
 * It would pull him back to that wall, or off the ledge he catches.
 */
internal fun TraversalComponent.withoutHeldStick(input: TraversalInput): TraversalInput {
    val held = heldStick ?: return input
    val length = input.move.length()
    val stands = !active && input.grounded
    if (stands || length < ledgeTuning.stickThreshold || input.move.dot(held) < STICK_TURNED * length) heldStick = null
    return if (heldStick == null) input else input.copy(move = Vector3f())
}

/** Off the ledge, wall or ladder he holds. False: something is close behind him, and he stays. */
internal fun TraversalStep.jumpBack(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): Boolean {
    val normal = c.hold?.normal ?: c.climbHold?.normal ?: return false
    val feet = Vector3f(c.placedFeet ?: body.feet)
    if (!JumpBackPlanner.free(feet, normal, c.jumpBack, c.ledgeTuning, probeOf(input))) {
        c.refuse(TraversalState.JUMP_BACK, MoveRefusalReason.BLOCKED, input)
        return false
    }
    val clip = clipOf(c, TraversalState.JUMP_BACK.name, MoveClips.JUMP_BACK)
    val move = JumpBackPlanner.push(feet, normal, clip, c.jumpBack)
    c.jump = JumpBack(clip).also { it.wallYaw = move.yaw }
    c.move = move
    c.path = null
    c.approach = Approach(feet, feet, Vector3f(body.velocity).sub(c.carrier.velocityAt(feet)))
    c.heldStick = Vector3f(input.move).takeIf { towards(input, normal, c) }?.normalize()
    c.state = TraversalState.JUMP_BACK
    c.pose = ""
    c.time = 0f
    c.presses.clear()
    jumpingBack(c, body, input, dt)
    return true
}

/** Held by the push; then he flies, and the turn goes on until he lands, catches something or the clip is over. */
internal fun TraversalStep.jumpingBack(
    c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
): TraversalEvent {
    val jump = c.jump ?: return finish(c, body, null, null)
    val move = c.move ?: return flying(c, jump, body, input, dt)
    val left = move.release - c.time
    c.time += dt
    jump.wallYaw = move.yaw
    if (dt < left) {
        moveTo(c, body, move.at(c.time), dt)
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
    if (caught == TraversalEvent.STARTED) return TraversalEvent.MOVING
    if (caught == TraversalEvent.FINISHED) return caught
    c.time += dt
    val over = c.time >= jump.clip.duration
    val ends = lands || over
    body.face(if (ends) jump.yaw(jump.clip.duration) else jump.bodyYaw(c.time))
    return if (ends) finish(c, body, null, null) else TraversalEvent.MOVING
}

/**
 * Share of the hands' hold, [time] seconds into the push. The clip has its hands on an [edge] and keeps them there; the
 * grips of a wall or a ladder are elsewhere, so the hands leave them slowly from the start.
 */
internal fun handHold(name: String, time: Float, edge: Boolean): Float {
    val off = if (name == TraversalGoals.RIGHT_HAND) RIGHT_HAND_OFF else LEFT_HAND_OFF
    return if (edge) (1f - (time - off) / HAND_FADE).coerceIn(0f, 1f)
    else 1f - MotionWarp.progress(0f, off + HAND_FADE, time)
}

/** Cosine of 60 degrees. */
private const val STICK_TURNED = 0.5f

/** m/s. */
private const val RISING = 0.5f

/** Seconds into the push: he opens to the right, so that hand goes first. */
private const val RIGHT_HAND_OFF = 0.11f
private const val LEFT_HAND_OFF = 0.14f
private const val HAND_FADE = 0.05f
