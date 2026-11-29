package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Maps a skeleton to physics bodies and constraints for a [RagdollComponent]: the Mixamo humanoid bones when the rig
 * has them, else one body per bone that has children (any other rig; a one-bone rig gets one body).
 */
object RagdollBuilder {// TODO: move

    private const val MIXAMO_ROOT = "mixamorig:Hips"

    /** Mixamo bones that get a body, with their share of the total mass. */
    private val MIXAMO_PARTS = mapOf(
        "mixamorig:Hips" to 0.15f,
        "mixamorig:Spine" to 0.10f,
        "mixamorig:Spine1" to 0.10f,
        "mixamorig:Spine2" to 0.10f,
        "mixamorig:Head" to 0.05f,

        "mixamorig:LeftUpLeg" to 0.10f,
        "mixamorig:LeftLeg" to 0.05f,
        "mixamorig:RightUpLeg" to 0.10f,
        "mixamorig:RightLeg" to 0.05f,

        "mixamorig:LeftArm" to 0.05f,
        "mixamorig:LeftForeArm" to 0.05f,
        "mixamorig:RightArm" to 0.05f,
        "mixamorig:RightForeArm" to 0.05f
    )

    private val MIXAMO_JOINTS = listOf(
        "mixamorig:Hips" to "mixamorig:Spine",
        "mixamorig:Spine" to "mixamorig:Spine1",
        "mixamorig:Spine1" to "mixamorig:Spine2",
        "mixamorig:Spine2" to "mixamorig:Head",
        "mixamorig:Hips" to "mixamorig:LeftUpLeg",
        "mixamorig:LeftUpLeg" to "mixamorig:LeftLeg",
        "mixamorig:Hips" to "mixamorig:RightUpLeg",
        "mixamorig:RightUpLeg" to "mixamorig:RightLeg",
        "mixamorig:Spine2" to "mixamorig:LeftArm",
        "mixamorig:LeftArm" to "mixamorig:LeftForeArm",
        "mixamorig:Spine2" to "mixamorig:RightArm",
        "mixamorig:RightArm" to "mixamorig:RightForeArm",
    )

    /**
     * Builds a ragdoll configuration for a standard mixamorig skeleton.
     * Maps essential bones to capsule colliders and connects them with cone-twist constraints.
     */
    fun buildMixamoRagdoll(physics: IPhysics3D, skeleton: Skeleton, totalMass: Float = 70f): RagdollComponent =
        RagdollComponent().also { buildInto(physics, skeleton, it, totalMass) }

    /**
     * Fills [ragdoll] with kinematic bone bodies (added to [physics]) and joints (not yet added: the physics system adds
     * them with the component). Mixamo rigs get the humanoid layout; other rigs one body per bone that has children,
     * jointed to the nearest ancestor with a body (the root alone when no bone has children). Returns false (and builds
     * nothing) only when the Mixamo bones that get bodies are all missing.
     */
    fun buildInto(physics: IPhysics3D, skeleton: Skeleton, ragdoll: RagdollComponent, totalMass: Float = 70f): Boolean {
        val pairs: List<Pair<String, String>>
        val parts: Map<String, Float>
        if (skeleton.getBoneByName(MIXAMO_ROOT) != null) {
            parts = MIXAMO_PARTS.filterKeys { skeleton.getBoneByName(it) != null }
            pairs = MIXAMO_JOINTS
        } else {
            // A rig of leaf bones only (a single root) still gets one body, so the object falls as a whole
            val bodies = skeleton.getAllBones().filter { it.children.isNotEmpty() }.ifEmpty { listOf(skeleton.rootBone) }
            parts = bodies.associate { it.name to 1f / bodies.size }
            pairs = genericJoints(skeleton.rootBone, null, parts.keys)
        }
        if (parts.isEmpty()) return false

        // Bodies for mapped bones
        parts.forEach { (boneName, massFraction) ->
            // Approximate capsule size
            val shape = ColliderShape.Capsule(0.1f, 0.3f, 1)
            val body = physics.createRigidBody(shape, totalMass * massFraction)
            // Initialize as kinematic (animated mode by default)
            body.isKinematic = true
            ragdoll.boneBodies[boneName] = body
        }

        // Structural constraints (joints)
        pairs.forEach { (parent, child) -> connectBones(ragdoll, parent, child) }
        return true
    }

    /** Parent-child pairs between bodied bones, skipping bones without a body. */
    private fun genericJoints(bone: Bone, bodiedAncestor: String?, bodied: Set<String>, out: MutableList<Pair<String, String>> = ArrayList()): List<Pair<String, String>> {
        val hasBody = bone.name in bodied
        if (hasBody && bodiedAncestor != null) out += bodiedAncestor to bone.name
        val next = if (hasBody) bone.name else bodiedAncestor
        bone.children.forEach { genericJoints(it, next, bodied, out) }
        return out
    }

    /**
     * Moves each bone body to its bone's pose: [objectWorld] times the GameObject-space [globalTransforms] (indexed by
     * bone index), so a freshly built ragdoll starts where the character stands instead of at the origin.
     */
    fun placeAtPose(ragdoll: RagdollComponent, skeleton: Skeleton, globalTransforms: Array<Matrix4f>, objectWorld: Matrix4f) {
        val world = Matrix4f()
        val position = Vector3f()
        val rotation = Quaternionf()
        ragdoll.boneBodies.forEach { (name, body) ->
            val bone = skeleton.getBoneByName(name) ?: return@forEach
            if (bone.index !in globalTransforms.indices) return@forEach
            objectWorld.mul(globalTransforms[bone.index], world)
            body.setLocation(world.getTranslation(position))
            body.setRotation(world.getUnnormalizedRotation(rotation).normalize())
        }
    }

    private fun connectBones(ragdoll: RagdollComponent, parentName: String, childName: String) {
        val bodyA = ragdoll.boneBodies[parentName] ?: return
        val bodyB = ragdoll.boneBodies[childName] ?: return

        // Approximate pivot points for a generic humanoid structure.
        // In a comprehensive implementation, these would be derived from the skeleton's bind pose.
        val joint = ConeTwistConstraint3D(
            bodyA = bodyA,
            bodyB = bodyB,
            pivotA = Vector3f(0f, 0.15f, 0f),  // Top of parent bone
            pivotB = Vector3f(0f, -0.15f, 0f), // Bottom of child bone
            rotA = Matrix3f().identity(),
            rotB = Matrix3f().identity(),
            swingSpan1 = 0.5f,
            swingSpan2 = 0.5f,
            twistSpan = 0.2f
        )

        ragdoll.joints.add(joint)
    }
}
