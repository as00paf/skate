package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

/** Matches every collision layer. */
const val ALL_LAYERS = -1

/**
 * Result of a raycast or shape sweep. [fraction] is the hit position along the query, from 0 (start) to 1 (end).
 * [part] is set when the query met a part of [gameObject] ([IPhysics3D.attachPart]) and not its own body: for a
 * ragdoll, one of `RagdollComponent.boneBodies`.
 */
data class PhysicsHit(
    val gameObject: GameObject?,
    val point: Vector3f,
    val normal: Vector3f,
    val fraction: Float,
    val part: IRigidBodyHandle? = null,
)

interface PhysicsContactListener {
    /** Called once when two non-trigger bodies start touching. */
    fun onCollisionStarted(a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float)

    /** Called once when two bodies that [onCollisionStarted] stop touching; not when one of them is removed. */
    fun onCollisionEnded(a: GameObject, b: GameObject) {}

    fun onTriggerEnter(trigger: GameObject, other: GameObject)

    fun onTriggerExit(trigger: GameObject, other: GameObject)
}
