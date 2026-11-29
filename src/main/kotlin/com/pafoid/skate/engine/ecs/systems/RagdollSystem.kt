package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Couples a skinned character's pose with its ragdoll bodies. Animated: bodies follow their bones (kinematic).
 * Ragdolled: bones with a body follow it (through [RagdollComponent.bodyOffsets], keeping the bone's scale), and every
 * other bone (hands, fingers, toes, end bones) rides along with its parent, so the skin never stretches between a
 * simulated limb and where the animation would have put its children.
 */
class RagdollSystem : System(priority = ExecutionPriority.DEFAULT) {
    override val runsAfter = listOf(AnimationSystem::class)

    private val tempVec = Vector3f()
    private val tempScale = Vector3f()
    private val tempQuat = Quaternionf()
    private val tempMat = Matrix4f()
    private val invGoMat = Matrix4f()
    private val tempWorldMat = Matrix4f()

    /** Parent matrices for bones without an index (non-bone nodes like an armature root), one per depth. */
    private val nodeStack = ArrayList<Matrix4f>()

    private val ragdolls = query(SkeletonComponent::class, RagdollComponent::class, Transform::class, topLevelOnly = true)

    /** Resolves bone names to indices; redone only when the skeleton or the set of bone bodies changes. */
    private fun bindingsFor(ragdoll: RagdollComponent, skeleton: Skeleton): Array<RagdollComponent.BoneBinding> {
        if (ragdoll.boundSkeleton !== skeleton || ragdoll.boundBodyCount != ragdoll.boneBodies.size) {
            ragdoll.bindings = ragdoll.boneBodies.keys.mapNotNull { name ->
                skeleton.getBoneByName(name)?.let {
                    val offset = Matrix4f(ragdoll.bodyOffsets[name] ?: Matrix4f())
                    RagdollComponent.BoneBinding(name, it.index, offset, Matrix4f(offset).invert())
                }
            }.toTypedArray()
            ragdoll.bindingByBone = arrayOfNulls<RagdollComponent.BoneBinding>(skeleton.boneCount).also { byBone ->
                ragdoll.bindings.forEach { if (it.boneIndex in byBone.indices) byBone[it.boneIndex] = it }
            }
            ragdoll.boundSkeleton = skeleton
            ragdoll.boundBodyCount = ragdoll.boneBodies.size
        }
        return ragdoll.bindings
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        ragdolls.forEach { go ->
            val ragdoll = go.getComponent<RagdollComponent>() ?: return@forEach
            val skeletonComp = go.getComponent<SkeletonComponent>() ?: return@forEach
            val goTransform = go.getComponent<Transform>() ?: return@forEach

            val pose = skeletonComp.pose
            val skeleton = pose.skeleton

            when (ragdoll.state) {
                RagdollState.RAGDOLL -> {
                    // Physics drives bones: rebuild the GameObject-space globals top-down, then the skin matrices.
                    bindingsFor(ragdoll, skeleton)
                    goTransform.worldMatrix.invert(invGoMat)
                    poseFromBodies(ragdoll, pose, skeleton.rootBone, null, goTransform.worldMatrix, 0)
                    SkeletonMath.buildSkinMatricesFromGlobal(pose, skeletonComp.matrixPalette)
                    skeletonComp.markPaletteDirty()
                }

                RagdollState.ANIMATED -> {
                    // Animation drives physics (Kinematic sync)
                    val bindings = bindingsFor(ragdoll, skeleton)
                    for (i in bindings.indices) {
                        val binding = bindings[i]
                        val body = ragdoll.boneBodies[binding.name] ?: continue
                        if (binding.boneIndex !in pose.globalTransforms.indices) continue

                        // Bone in world space, unscaled, then the body's offset along it
                        goTransform.worldMatrix.mul(pose.globalTransforms[binding.boneIndex], tempWorldMat)
                        tempWorldMat.getTranslation(tempVec)
                        tempWorldMat.getUnnormalizedRotation(tempQuat).normalize()
                        tempMat.translationRotate(tempVec, tempQuat).mul(binding.bodyFromBone)

                        body.setLocation(tempMat.getTranslation(tempVec))
                        body.setRotation(tempMat.getUnnormalizedRotation(tempQuat).normalize())

                        // Ensure body is kinematic while animated
                        if (!body.isKinematic) {
                            body.isKinematic = true
                        }
                    }
                }

                RagdollState.BLENDING -> {
                    // Interpolate from physics to animation or vice-versa
                    // Simplified: just fall back to ANIMATED for now.
                    ragdoll.state = RagdollState.ANIMATED
                }
            }
        }
    }

    /**
     * Sets [bone]'s GameObject-space global: from its body when it has one, else [parent] times its animated local;
     * then recurses. [parent] null means the skeleton root (identity parent).
     */
    private fun poseFromBodies(ragdoll: RagdollComponent, pose: SkeletonPose, bone: Bone, parent: Matrix4f?, goWorld: Matrix4f, depth: Int) {
        val index = bone.index
        val valid = index in pose.globalTransforms.indices
        val out: Matrix4f = if (valid) pose.globalTransforms[index] else nodeAt(depth)
        val binding = if (valid) ragdoll.bindingByBone.getOrNull(index) else null
        val body = binding?.let { ragdoll.boneBodies[it.name] }
        if (binding != null && body != null) {
            // The animated global's world scale survives (bodies are unscaled), so the skin keeps its size
            goWorld.mul(out, tempWorldMat).getScale(tempScale)
            body.getLocation(tempVec)
            body.getRotation(tempQuat)
            tempMat.translationRotate(tempVec, tempQuat).mul(binding.boneFromBody).scale(tempScale)
            invGoMat.mul(tempMat, out)
        } else {
            val local = if (valid) pose.localTransforms[index] else bone.localTransform
            if (parent != null) parent.mul(local, out) else out.set(local)
        }
        for (child in bone.children) poseFromBodies(ragdoll, pose, child, out, goWorld, depth + 1)
    }

    private fun nodeAt(depth: Int): Matrix4f {
        while (nodeStack.size <= depth) nodeStack += Matrix4f()
        return nodeStack[depth]
    }
}
