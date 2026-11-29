package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Physics bones of a skinned character. Bones and joints are runtime objects: code may fill them with
 * [RagdollBuilder][com.pafoid.skate.engine.physics3d.RagdollBuilder], and a component left empty (one placed in a scene,
 * or loaded from a saved one) gets them built by the physics system from the object's [SkeletonComponent] when Play
 * starts (PHY-43).
 */
@Serializable
data class RagdollComponent(
    /** Runtime state (ANI-35): gameplay switches it; not saved, so a loaded ragdoll starts animated. */
    @Transient
    var state: RagdollState = RagdollState.ANIMATED,
    @Transient // Managed manually, do not serialize raw physics objects
    val boneBodies: MutableMap<String, IRigidBodyHandle> = mutableMapOf<String, IRigidBodyHandle>(),
    @Transient
    val joints: MutableList<IPhysicsConstraint> = mutableListOf<IPhysicsConstraint>(),
    /** Mass shared by the bones the physics system builds (kg). */
    var totalMass: Float = DEFAULT_TOTAL_MASS,
    /** Seconds of Play after which the ragdoll goes limp on its own; negative: only gameplay switches [state]. */
    var ragdollAfterSeconds: Float = -1f,
) : Component() {
    /** A bone name resolved to its skeleton index once, so per-frame sync does no name searches. */
    class BoneBinding(val name: String, val boneIndex: Int)

    @Transient
    internal var bindings: Array<BoneBinding> = emptyArray()

    @Transient
    internal var boundSkeleton: Skeleton? = null

    @Transient
    internal var boundBodyCount = -1

    /** True once the bones exist (built by the physics system, or supplied by code). */
    @Transient
    var bonesBuilt = false
        internal set

    /** Simulated seconds since the bones joined the world, for [ragdollAfterSeconds]. */
    @Transient
    internal var playTime = 0f

    companion object {
        const val DEFAULT_TOTAL_MASS = 70f
    }
}
