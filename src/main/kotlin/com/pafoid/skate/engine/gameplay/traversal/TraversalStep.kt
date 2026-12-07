package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/** The traversal move playing (ANI-33 §4.4). Ledge grab, hang, shimmy and climb come with slice i6. */
enum class TraversalState { NONE, VAULT }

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

/** This frame's input to a traversal: the facing, the horizontal speed, the ground and the jump press. */
data class TraversalInput(
    /** Horizontal facing (unit). */
    val forward: Vector3f,
    val speed: Float,
    val grounded: Boolean,
    val jumpPressed: Boolean,
    val layerMask: Int = ALL_LAYERS,
    val exclude: IPhysicsBody3D? = null,
)

/**
 * The traversal rules (GPL-55, slice i5: the vault), free of ECS, window and GL. All state is in the
 * [TraversalComponent]. Each frame, standing on the ground and not in a move, the sensor reads what is ahead; a VAULT
 * starts on a jump press (contextual jump, human Q5) or, with `autoVault`, at `autoVaultSpeed` or faster. A move that
 * starts makes the body kinematic and places it along the warped path every frame; at the end the body is dynamic again
 * and leaves with the run-up's speed.
 */
class TraversalStep(private val queries: ScenePhysicsQueries) {

    private val probes = IkProbes(queries)
    private val point = Vector3f()
    private val velocity = Vector3f()

    /** Advances [c] by [dt] for [body] from [input]. */
    fun update(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        if (c.state == TraversalState.VAULT) return advance(c, body, dt)
        val sensor = c.sensor ?: TraversalSensor(probes, c.bands.sanitized()).also { c.sensor = it }
        sensor.bands = c.bands.sanitized()
        if (!c.vault || !input.grounded) return TraversalEvent.NONE
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        if (reading?.move != TraversalMove.VAULT) return TraversalEvent.NONE
        if (!wants(c, input)) return TraversalEvent.NONE

        val result = VaultPlanner.plan(body.feet, input.speed, reading, c.vaultTuning, sensor.bands, queries, input.layerMask, input.exclude)
        c.lastRefusal = result.refusal
        val plan = result.plan ?: return TraversalEvent.REFUSED
        c.plan = plan
        c.state = TraversalState.VAULT
        c.time = 0f
        body.kinematic = true
        body.face(plan.yaw)
        return TraversalEvent.STARTED
    }

    /** Whether the character asks for the vault: a jump press, or running into it fast enough with auto-vault on. */
    fun wants(c: TraversalComponent, input: TraversalInput): Boolean =
        input.jumpPressed || (c.autoVault && input.speed >= c.autoVaultSpeed)

    private fun advance(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val plan = c.plan ?: return finish(c, body, null)
        c.time = (c.time + dt * plan.rate).coerceAtMost(plan.duration)
        point.set(MotionWarp.sample(plan.path, c.time).position)
        if (c.time >= plan.duration) return finish(c, body, plan)
        velocity.set(point).sub(body.feet).div(dt.coerceAtLeast(MIN_DT))
        body.place(point, velocity)
        return TraversalEvent.MOVING
    }

    /** Ends the move at its landing with its exit velocity, back to a dynamic body. */
    private fun finish(c: TraversalComponent, body: TraversalBody, plan: VaultPlan?): TraversalEvent {
        if (plan != null) body.place(plan.landing, plan.exitVelocity)
        body.kinematic = false
        c.state = TraversalState.NONE
        c.plan = null
        c.time = 0f
        c.sensor?.reset()
        return TraversalEvent.FINISHED
    }

    private companion object {
        const val MIN_DT = 1e-4f
    }
}
