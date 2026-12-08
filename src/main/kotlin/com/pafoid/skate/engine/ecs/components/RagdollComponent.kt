package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.constraints.IPhysicsConstraint
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * Physics bones of a skinned character. Bones and joints are runtime objects: code may fill them with
 * [RagdollBuilder], and a component left empty (one placed in a scene, or loaded from a saved one) gets them built by
 * the physics system from the object's [SkeletonComponent] and its [profile] when Play starts.
 */
@Serializable
data class RagdollComponent(
    /** Runtime state: gameplay switches it; not saved, so a loaded ragdoll starts animated. */
    @Transient
    var state: RagdollState = RagdollState.ANIMATED,
    @Transient // Managed manually, do not serialize raw physics objects
    val boneBodies: MutableMap<String, IRigidBodyHandle> = mutableMapOf<String, IRigidBodyHandle>(),
    @Transient
    val joints: MutableList<IPhysicsConstraint> = mutableListOf<IPhysicsConstraint>(),
    /** Mass shared by the bones the physics system builds (kg). */
    var totalMass: Float = DEFAULT_RAGDOLL_MASS,
    /** Seconds of Play after which the ragdoll goes limp on its own; negative: only gameplay switches [state]. */
    var ragdollAfterSeconds: Float = -1f,
    /**
     * Strength of the joint motors that pull a [RagdollState.POWERED] ragdoll toward the animation pose (PHY-19b): it
     * scales their torque limit. Read when the bones are built (Play).
     */
    var motorStrength: Float = 1f,
    /**
     * Bone-to-body mapping, mass shares and joint limits the bones are built from (PHY-34). Empty: automatic
     * ([RagdollBuilder.autoProfile]). Loaded from and saved to [profileRef] by the inspector.
     */
    var profile: RagdollProfile = RagdollProfile(),
    /**
     * The `*.ragdoll.json` asset [profile] was last loaded from or saved to in this editor session (a project-relative
     * path), where "Save" writes; empty for none. Not saved: the scene keeps the profile itself.
     */
    @Transient var profileRef: String = "",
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

    /**
     * Per joint, its motor target for [RagdollState.POWERED] (see `RagdollMotorTargets`), computed by the ragdoll system
     * from the animation pose and applied by the physics system each fixed step; null where there is none yet.
     */
    @Transient
    var motorTargets: Array<Quaternionf?> = emptyArray()
        internal set

    /** Per joint, the bones and frames its motor target is computed from; rebuilt with [bindings]. */
    class JointBinding(
        val joint: Int, val parentBone: Int, val childBone: Int,
        val offsetA: Quaternionf, val offsetB: Quaternionf, val frameA: Matrix3f, val frameB: Matrix3f,
    )

    @Transient
    internal var jointBindings: Array<JointBinding> = emptyArray()

    @Transient
    internal var boundJointCount = -1

    /** True while the physics system has motors driving the joints. */
    @Transient
    internal var motorsActive = false

    /** True once POWERED fell back to limp on a backend without joint motors (warned once). */
    @Transient
    var poweredFellBack = false
        internal set

    /** Simulated seconds since the bones joined the world, for [ragdollAfterSeconds]. */
    @Transient
    internal var playTime = 0f
}

const val DEFAULT_RAGDOLL_MASS = 70f
