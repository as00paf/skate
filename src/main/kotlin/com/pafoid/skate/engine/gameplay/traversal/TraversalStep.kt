package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/**
 * The traversal move playing (ANI-33 §4.4): the vault (slice i5); the ledge grab, hang, shimmy and climb up (slice i6).
 * Dropping from a hang is instant: the body is dynamic again the same frame (back to NONE).
 */
enum class TraversalState { NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP }

/** What happened to a character's traversal this frame. */
enum class TraversalEvent {
    /** No move; locomotion moves the character. */
    NONE,

    /** A move started this frame (the body is kinematic from now on). */
    STARTED,

    /** A move goes on. */
    MOVING,

    /** The move ended this frame: the body is dynamic again, with the exit velocity. */
    FINISHED,

    /** The sensor offered a move and the character asked for it, but it was refused ([TraversalComponent.lastRefusal]). */
    REFUSED,
}

/** The body a traversal moves: where its feet are and how it moves. Physics in the game, a fake in tests. */
interface TraversalBody {
    /** World position of the feet. */
    val feet: Vector3f

    /** Kinematic: the move places it; dynamic: physics moves it. */
    var kinematic: Boolean

    /** Puts the feet at [feet], moving at [velocity] (m/s). */
    fun place(feet: Vector3f, velocity: Vector3f)

    /** Turns the body to [yaw] radians about +Y (0 = +Z). */
    fun face(yaw: Float)
}

/** This frame's input to a traversal: the facing, the horizontal speed, the ground, the jump press and the stick. */
data class TraversalInput(
    /** Horizontal facing (unit). */
    val forward: Vector3f,
    val speed: Float,
    val grounded: Boolean,
    val jumpPressed: Boolean,
    /** The stick in the world, horizontal, length 0..1 (while hanging: sideways shimmies, toward the wall climbs, away drops). */
    val move: Vector3f = Vector3f(),
    /** Let go of a ledge (the crouch action). */
    val dropPressed: Boolean = false,
    val layerMask: Int = ALL_LAYERS,
    val exclude: IPhysicsBody3D? = null,
)

/**
 * The traversal rules (GPL-55 vault, GPL-56 ledges), free of ECS, window and GL. All state is in the
 * [TraversalComponent]. Each frame, standing on the ground and not in a move, the sensor reads what is ahead:
 *
 * - a VAULT starts on a jump press (contextual jump, human Q5) or, with `autoVault`, at `autoVaultSpeed` or faster;
 *   the body follows the warped path and leaves with the run-up's speed;
 * - a LEDGE is grabbed on a jump press: the body jumps up to the hang under the edge (GRAB), then HANGs, kinematic and
 *   attached to the edge. While hanging, the stick sideways SHIMMIES along the edge, stopping where it ends; the jump or
 *   the stick toward the wall climbs up (CLIMB_UP) when there is room to stand on the top; the crouch or the stick away
 *   from the wall drops: the body is dynamic again and falls.
 */
class TraversalStep(private val queries: ScenePhysicsQueries) {

    private val probes = IkProbes(queries)
    private val point = Vector3f()
    private val velocity = Vector3f()

    /** Advances [c] by [dt] for [body] from [input]. */
    fun update(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent = when (c.state) {
        TraversalState.VAULT -> advance(c, body, dt)
        TraversalState.GRAB -> grabbing(c, body, dt)
        TraversalState.HANG, TraversalState.SHIMMY -> hanging(c, body, input, dt)
        TraversalState.CLIMB_UP -> climbing(c, body, dt)
        TraversalState.NONE -> idle(c, body, input)
    }

    private fun idle(c: TraversalComponent, body: TraversalBody, input: TraversalInput): TraversalEvent {
        val sensor = c.sensor ?: TraversalSensor(probes, c.bands.sanitized()).also { c.sensor = it }
        sensor.bands = c.bands.sanitized()
        if (!(c.vault || c.ledge) || !input.grounded) return TraversalEvent.NONE
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        return when {
            reading?.move == TraversalMove.VAULT && c.vault && wants(c, input) -> startVault(c, body, input, reading, sensor.bands)
            reading?.move == TraversalMove.LEDGE && c.ledge && input.jumpPressed -> startGrab(c, body, input, reading)
            else -> TraversalEvent.NONE
        }
    }

    private fun startVault(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult, bands: TraversalBands): TraversalEvent {
        val result = VaultPlanner.plan(body.feet, input.speed, reading, c.vaultTuning, bands, queries, input.layerMask, input.exclude)
        c.lastRefusal = result.refusal
        val plan = result.plan ?: return TraversalEvent.REFUSED
        c.plan = plan
        c.state = TraversalState.VAULT
        c.time = 0f
        body.kinematic = true
        body.face(plan.yaw)
        return TraversalEvent.STARTED
    }

    private fun startGrab(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val grab = LedgePlanner.grab(body.feet, reading, c.ledgeTuning, queries, input.layerMask, input.exclude)
        c.lastLedgeRefusal = grab.refusal
        val hold = grab.hold ?: return TraversalEvent.REFUSED
        c.hold = hold
        c.path = grab.path
        c.state = TraversalState.GRAB
        c.time = 0f
        body.kinematic = true
        body.face(hold.yaw)
        return TraversalEvent.STARTED
    }

    /** Whether the character asks for the vault: a jump press, or running into it fast enough with auto-vault on. */
    fun wants(c: TraversalComponent, input: TraversalInput): Boolean =
        input.jumpPressed || (c.autoVault && input.speed >= c.autoVaultSpeed)

    private fun advance(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val plan = c.plan ?: return finish(c, body, null, null)
        c.time = (c.time + dt * plan.rate).coerceAtMost(plan.duration)
        point.set(MotionWarp.sample(plan.path, c.time).position)
        if (c.time >= plan.duration) return finish(c, body, plan.landing, plan.exitVelocity)
        moveTo(body, point, dt)
        return TraversalEvent.MOVING
    }

    /** The jump up to the hang; on arrival, HANG. */
    private fun grabbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) {
            body.place(hold.feet(c.ledgeTuning, point), ZERO)
            c.state = TraversalState.HANG
            c.path = null
            c.time = 0f
            return TraversalEvent.MOVING
        }
        moveTo(body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** Hanging: drop, climb up, shimmy along the edge, or stay. */
    private fun hanging(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val tuning = c.ledgeTuning
        val push = -input.move.dot(hold.normal)
        val strafe = input.move.dot(hold.right)
        if (input.dropPressed || push <= -tuning.stickThreshold) {
            // Let go: dynamic again where it hangs, pushed off the wall; gravity takes it from here.
            return finish(c, body, hold.feet(tuning), Vector3f(hold.normal).mul(tuning.dropPush))
        }
        if (input.jumpPressed || push >= tuning.stickThreshold) {
            val path = LedgePlanner.climb(hold, tuning, queries, input.layerMask, input.exclude)
            c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
            if (path != null) {
                c.path = path
                c.state = TraversalState.CLIMB_UP
                c.time = 0f
                return TraversalEvent.MOVING
            }
            if (input.jumpPressed) {
                body.place(hold.feet(tuning, point), ZERO)
                return TraversalEvent.REFUSED
            }
        }
        if (kotlin.math.abs(strafe) >= tuning.stickThreshold) {
            hold.offset = LedgePlanner.shimmy(hold, strafe, tuning, dt)
            c.state = TraversalState.SHIMMY
        } else {
            c.state = TraversalState.HANG
        }
        moveTo(body, hold.feet(tuning, Vector3f()), dt)
        return TraversalEvent.MOVING
    }

    /** Up the wall and onto the top; at the end the body stands there, dynamic. */
    private fun climbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) return finish(c, body, path.end, ZERO)
        moveTo(body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** Places the body at [to], moving at the speed that took it there this frame. */
    private fun moveTo(body: TraversalBody, to: Vector3f, dt: Float) {
        velocity.set(to).sub(body.feet).div(dt.coerceAtLeast(MIN_DT))
        body.place(to, velocity)
    }

    /** Ends the move with the body at [at] moving at [exit] (when given), back to a dynamic body. */
    private fun finish(c: TraversalComponent, body: TraversalBody, at: Vector3f?, exit: Vector3f?): TraversalEvent {
        if (at != null && exit != null) body.place(Vector3f(at), Vector3f(exit))
        body.kinematic = false
        c.state = TraversalState.NONE
        c.plan = null
        c.hold = null
        c.path = null
        c.time = 0f
        c.sensor?.reset()
        return TraversalEvent.FINISHED
    }

    private companion object {
        const val MIN_DT = 1e-4f
        /** A fresh zero vector (the body keeps what it is given). */
        val ZERO: Vector3f get() = Vector3f()
    }
}
