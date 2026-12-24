package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.IPhysics3D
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
 * Bones and joints are runtime objects; an empty component gets them built from the object's skeleton and [profile] in
 * Play.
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
    /** Scales the motor torque limit of a POWERED ragdoll; read when the bones are built. */
    var motorStrength: Float = 1f,
    /** Empty means automatic ([RagdollBuilder.autoProfile]). */
    var profile: RagdollProfile = RagdollProfile(),
    /**
     * The `*.ragdoll.json` asset "Save" writes to (project-relative); not saved, the scene keeps the profile itself.
     */
    @Transient var profileRef: String = "",
) : Component() {
    /** Resolved once, so per-frame sync does no name searches. [bodyFromBone] is in the bone's unscaled frame. */
    class BoneBinding(val name: String, val boneIndex: Int, val bodyFromBone: Matrix4f, val boneFromBody: Matrix4f)

    /** Per bone, the body's frame in the bone's unscaled frame in metres; a missing entry means identity. */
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

    /** The object the bones are parts of ([IPhysics3D.attachPart]). */
    @Transient
    internal var boneOwner: GameObject? = null

    /** The bones let characters through ([IPhysics3D.setPassable]). */
    @Transient
    internal var bonesPassable = false

    /** True once the bones exist (built by the physics system, or supplied by code). */
    @Transient
    var bonesBuilt = false
        internal set

    /** Per joint, the POWERED motor target from the animation pose, applied by the physics system each fixed step. */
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

    @Transient
    internal var motorsActive = false

    /** True once POWERED fell back to limp on a backend without joint motors (warned once). */
    @Transient
    var poweredFellBack = false
        internal set

    /** Simulated seconds since the bones joined the world, for [ragdollAfterSeconds]. */
    @Transient
    internal var playTime = 0f

    /** Bone body poses relative to the object, kept while it is inactive so the ragdoll resumes as it lay. */
    @Transient
    internal var parkedPose: Map<String, Matrix4f> = emptyMap()

    /** Forgets bones and joints that left the world; the physics system builds new ones. */
    internal fun forgetBones() {
        boneBodies.clear()
        joints.clear()
        boneOwner = null
        bonesPassable = false
        bonesBuilt = false
        boundBodyCount = -1
        boundJointCount = -1
        motorsActive = false
    }
}

const val DEFAULT_RAGDOLL_MASS = 70f
