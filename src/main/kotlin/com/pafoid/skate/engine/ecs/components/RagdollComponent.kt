package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f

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
    /**
     * A bone name resolved to its skeleton index once, so per-frame sync does no name searches. [bodyFromBone] places
     * the body in the bone's (unscaled) frame; [boneFromBody] is its inverse.
     */
    class BoneBinding(val name: String, val boneIndex: Int, val bodyFromBone: Matrix4f, val boneFromBody: Matrix4f)

    /**
     * Per bone with a body: the body's frame in the bone's unscaled frame, in metres (a capsule lies along its bone,
     * so its centre is half-way to the next joint). Missing entries mean identity: the body sits on the bone.
     */
    @Transient
    val bodyOffsets: MutableMap<String, Matrix4f> = mutableMapOf()

    /** Bindings by bone index (null for bones without a body), rebuilt with [bindings]. */
    @Transient
    internal var bindingByBone: Array<BoneBinding?> = emptyArray()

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
