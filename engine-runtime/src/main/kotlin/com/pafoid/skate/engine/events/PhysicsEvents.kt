package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f

sealed class PhysicsEvent(eventName: String) : Event(eventName)

data class Landing(val velocity: Vector3f, val impactForce: Float) : PhysicsEvent("physics.landing")

/** Published once per object when it starts touching [other]; [normal] points away from [other]. */
data class Collision(
    val self: GameObject,
    val other: GameObject,
    val contactPoint: Vector3f,
    val normal: Vector3f,
    val impulse: Float = 0f,
) : PhysicsEvent("physics.collision")

/** Published once per object when it stops touching [other], after a [Collision]; not when either is removed. */
data class CollisionEnded(val self: GameObject, val other: GameObject) : PhysicsEvent("physics.collision_ended")

/** Published when [target] was put somewhere else on purpose in Play (a script's `teleport`), not for editor edits. */
data class Teleported(val target: GameObject) : PhysicsEvent("physics.teleported")

data class TriggerEntered(val trigger: GameObject, val other: GameObject) : PhysicsEvent("physics.trigger_entered")
data class TriggerExited(val trigger: GameObject, val other: GameObject) : PhysicsEvent("physics.trigger_exited")

/** A `MeshCollider3D.meshRef` model could not be loaded, so colliders using it were left out; once per reference. */
data class CollisionMeshUnavailable(val reference: String, val reason: String) : PhysicsEvent("physics.collision_mesh_unavailable")

/** The scene's physics world runs on [used] because [requested] could not start (e.g. missing Jolt natives). */
data class PhysicsBackendFellBack(
    val requested: PhysicsBackend,
    val used: PhysicsBackend,
    val reason: String,
) : PhysicsEvent("physics.backend_fallback")

/** Published once per body and water, for bodies whose `RigidBody3D.buoyancy` is not `OFF`. */
data class WaterEntered(val water: GameObject, val body: GameObject) : PhysicsEvent("physics.water_entered")

/** Also when the water or body went away while touching. */
data class WaterExited(val water: GameObject, val body: GameObject) : PhysicsEvent("physics.water_exited")

/** [type] is `"impact"`, or the caller's type. */
data class DestructibleDamaged(
    val target: GameObject,
    val amount: Float,
    val remaining: Float,
    val point: Vector3f,
    val type: String,
) : PhysicsEvent("physics.destructible_damaged")

/**
 * Published once before [target] is removed or replaced, so listeners can still read its Transform. [impulse] is 0 for
 * API damage; [pieces] is 0 for a removal, 1 for a swap. [seed] is a runtime fracture's cut (0 otherwise): a server
 * sends it with [point] and [impulse] so clients call `DestructionService.breakNow(target, point, impulse, seed)` and
 * get the same pieces. [attacker] fired the shot, set off the blast or is the object [target] hit; null when nobody
 * is known (API damage, a barrel's blast, a client's copy of a server's break).
 */
data class Fractured(
    val target: GameObject,
    val point: Vector3f,
    val impulse: Float,
    val surface: String,
    val mode: DestructionMode,
    val pieces: Int,
    val seed: Long = 0L,
    val attacker: GameObject? = null,
) : PhysicsEvent("physics.fractured")

/** A POWERED ragdoll on a backend without joint motors (Simple) stays limp; published once per ragdoll. */
data class PoweredRagdollFellBack(val ragdoll: GameObject) : PhysicsEvent("physics.powered_ragdoll_fell_back")
