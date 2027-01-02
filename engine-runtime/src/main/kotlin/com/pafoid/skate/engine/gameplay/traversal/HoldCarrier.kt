package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyFollower
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.getCenterOfMassLocation
import org.joml.Vector3f
import kotlin.math.atan2

/** Takes a move along with the object it is played on. Still objects cost nothing. */
class HoldCarrier {
    private val follower = BodyFollower()
    private var held: GameObject? = null
    private val pivot = Vector3f()
    private val shift = Vector3f()
    private val measured = Vector3f()
    private var sinceMoved = 0f

    /** Radians about world up that the last [advance] turned the object. */
    var yaw = 0f
        private set

    /** Holds on to [obstacle] from the pose it has now; null, or a body that cannot move, carries nothing. */
    fun hold(obstacle: GameObject?) {
        if (obstacle === held && follower.body === handleOf(obstacle)) return
        held = obstacle
        follower.follow(handleOf(obstacle))
        measured.zero()
        sinceMoved = 0f
    }

    /**
     * Reads how the object moved since the last call, seen from [at]; false when nothing moved. [hold] comes first in
     * every frame: a body that left the world must not be asked.
     */
    fun advance(at: Vector3f, dt: Float): Boolean {
        yaw = 0f
        if (follower.body == null) return false
        pivot.set(at)
        follower.displacement(pivot, shift)
        sinceMoved += dt
        val teleported = shift.length() > MAX_SPEED * sinceMoved
        val moved = !teleported && (shift.lengthSquared() > 0f || follower.turn.w < 1f)
        if (moved) {
            shift.div(sinceMoved, measured)
            sinceMoved = 0f
            yaw = 2f * atan2(follower.turn.y, follower.turn.w)
        } else if (teleported || sinceMoved > STILL_SECONDS) {
            measured.zero()
        }
        return moved
    }

    fun carry(point: Vector3f): Vector3f = point.sub(pivot).rotate(follower.turn).add(pivot).add(shift)

    fun turn(direction: Vector3f): Vector3f = direction.rotate(follower.turn)

    /**
     * The object's speed at [at], in m/s. One that is placed frame by frame has none of its own, and then it is the
     * speed it was seen to have.
     */
    fun velocityAt(at: Vector3f): Vector3f {
        val body = follower.body ?: return Vector3f()
        val spin = body.angularVelocity
        val own = body.linearVelocity
        val placed = !body.movesByVelocity || own.lengthSquared() + spin.lengthSquared() == 0f
        return if (placed) {
            Vector3f(measured)
        } else {
            spin.cross(Vector3f(at).sub(body.getCenterOfMassLocation(Vector3f()))).add(own)
        }
    }

    companion object {
        /** Metres per second: an object that went faster was teleported and takes nobody along. */
        private const val MAX_SPEED = 100f

        /** Seconds without a move after which an object rests: physics steps can be further apart than frames. */
        private const val STILL_SECONDS = 0.05f

        /** The body of [go], or of the object it is a part of, when it is one that can move. */
        private fun handleOf(go: GameObject?): IRigidBodyHandle? {
            val owner = generateSequence(go) { it.parent }.firstOrNull { it.getComponent<RigidBody3D>() != null }
            return owner?.getComponent<RigidBody3D>()?.rawBody?.takeIf { it.mass > 0f || it.isKinematic }
        }
    }
}

/** What the current move is played on. */
internal val TraversalComponent.obstacle: GameObject?
    get() = plan?.obstacle ?: hold?.obstacle ?: climbHold?.obstacle ?: barHold?.obstacle ?: move?.obstacle

/** Radians: how the current move faces, 0 = +Z. */
internal val TraversalComponent.facing: Float?
    get() = plan?.facing ?: hold?.yaw ?: climbHold?.yaw ?: barHold?.yaw ?: sideRun?.yaw ?: move?.yaw

/** The move goes where the object went that it is played on, and [body] faces it as before. */
internal fun TraversalComponent.follow(body: TraversalBody, dt: Float) {
    if (!active) return
    val carrier = carrier
    carrier.hold(obstacle)
    val feet = placedFeet ?: body.feet
    if (!carrier.advance(feet, dt)) return
    plan?.carry(carrier)
    path?.let { carrier.carry(it.points, it.hips) }
    move?.let {
        carrier.carry(it.path, it.hips)
        carrier.turn(it.exit)
        it.yaw += carrier.yaw
    }
    hold?.carry(carrier)
    hopping?.from?.carry(carrier)
    descent?.edge?.carry(carrier)
    descent?.climb?.carry(carrier)
    climbHold?.carry(carrier)
    barHold?.carry(carrier)
    approach?.carry(carrier)
    grips.forEach { grip ->
        carrier.carry(grip.position)
        grip.bend?.let(carrier::carry)
    }
    placedFeet = carrier.carry(Vector3f(feet))
    facing?.let(body::face)
}

private fun HoldCarrier.carry(points: List<WarpPoint>, hips: List<WarpPoint>?) {
    points.forEach { carry(it.position) }
    if (hips !== points) hips?.forEach { carry(it.position) }
}

private fun VaultPlan.carry(carrier: HoldCarrier) {
    carrier.carry(path, null)
    carrier.carry(leftHand)
    carrier.carry(rightHand)
    carrier.turn(exitVelocity)
    facing += carrier.yaw
}

private fun LedgeHold.carry(carrier: HoldCarrier) {
    carrier.carry(edge)
    carrier.turnLevel(normal)
    right.set(LedgePlanner.rightOf(Vector3f(normal).negate()))
    corner?.left?.carry(carrier)
    corner?.right?.carry(carrier)
}

private fun ClimbHold.carry(carrier: HoldCarrier) {
    carrier.carry(feet)
    carrier.turnLevel(normal)
    grips.values.forEach { it.carry(carrier) }
}

private fun BarHold.carry(carrier: HoldCarrier) {
    carrier.carry(hands)
    gap?.let {
        carrier.carry(it.from)
        carrier.carry(it.to)
    }
    carrier.turnLevel(along)
}

/** He stays upright on an object that tilts. */
private fun HoldCarrier.turnLevel(direction: Vector3f) {
    turn(direction).setComponent(1, 0f)
    if (direction.lengthSquared() > 0f) direction.normalize()
}
