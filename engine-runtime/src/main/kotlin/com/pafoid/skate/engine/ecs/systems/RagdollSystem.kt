package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.constraints.ConeTwistConstraint3D
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollMotorTargets
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Animated: bodies follow bones. Ragdolled: bones follow bodies, and bones without one ride with their parent, so the
 * skin never stretches. Powered: as ragdolled, plus motor targets from the animation pose.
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

    private val ragdolls =
        query(SkeletonComponent::class, RagdollComponent::class, Transform::class, nesting = Nesting.OUTERMOST)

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
            if (go.getComponent<Transform>() == null) return@forEach
            val goWorld = go.worldMatrix()

            val pose = skeletonComp.pose
            val skeleton = pose.skeleton

            when (ragdoll.state) {
                RagdollState.POWERED -> {
                    // Motor targets from the animation pose (applied by the physics system), then the skin as limp
                    bindingsFor(ragdoll, skeleton)
                    updateMotorTargets(ragdoll, pose)
                    goWorld.invert(invGoMat)
                    poseFromBodies(ragdoll, pose, skeleton.rootBone, null, goWorld, 0)
                    SkeletonMath.buildSkinMatricesFromGlobal(pose, skeletonComp.matrixPalette)
                    skeletonComp.markPaletteDirty()
                }

                RagdollState.RAGDOLL -> {
                    // Physics drives bones: rebuild the GameObject-space globals top-down, then the skin matrices.
                    bindingsFor(ragdoll, skeleton)
                    goWorld.invert(invGoMat)
                    poseFromBodies(ragdoll, pose, skeleton.rootBone, null, goWorld, 0)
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
                        goWorld.mul(pose.globalTransforms[binding.boneIndex], tempWorldMat)
                        tempWorldMat.getTranslation(tempVec)
                        tempWorldMat.getUnnormalizedRotation(tempQuat).normalize()
                        tempMat.translationRotate(tempVec, tempQuat).mul(binding.bodyFromBone)

                        body.setLocation(tempMat.getTranslation(tempVec))
                        body.setRotation(tempMat.getUnnormalizedRotation(tempQuat).normalize())

                        if (!body.isKinematic) {
                            body.isKinematic = true
                        }
                    }
                }

                RagdollState.BLENDING -> {
                    // Blending between physics and animation is not implemented: fall back to ANIMATED.
                    ragdoll.state = RagdollState.ANIMATED
                }
            }
        }
    }

    /** Animation-pose globals, rebuilt from the pose's local transforms (its globals hold the physics pose when powered). */
    private var animatedGlobals: Array<Matrix4f> = emptyArray()
    private val boneA = Quaternionf()
    private val boneB = Quaternionf()

    /** Per cone-twist joint, child frame relative to parent with both bones in the animation pose. */
    internal fun updateMotorTargets(ragdoll: RagdollComponent, pose: SkeletonPose) {
        val skeleton = pose.skeleton
        val bindings = jointBindingsFor(ragdoll, skeleton)
        if (ragdoll.motorTargets.size != ragdoll.joints.size) ragdoll.motorTargets = arrayOfNulls(ragdoll.joints.size)
        if (bindings.isEmpty()) return
        if (animatedGlobals.size < skeleton.boneCount) animatedGlobals = Array(skeleton.boneCount) { Matrix4f() }
        SkeletonMath.computeGlobalTransforms(skeleton.rootBone, pose.localTransforms, animatedGlobals)
        for (b in bindings) {
            animatedGlobals[b.parentBone].getNormalizedRotation(boneA)
            animatedGlobals[b.childBone].getNormalizedRotation(boneB)
            val out = ragdoll.motorTargets[b.joint] ?: Quaternionf().also { ragdoll.motorTargets[b.joint] = it }
            RagdollMotorTargets.target(boneA, boneB, b.offsetA, b.offsetB, b.frameA, b.frameB, out)
        }
    }

    /** Resolves each cone-twist joint's bodies to bones; redone only when the skeleton, bodies or joints change. */
    private fun jointBindingsFor(ragdoll: RagdollComponent, skeleton: Skeleton): Array<RagdollComponent.JointBinding> {
        if (ragdoll.boundJointCount == ragdoll.joints.size && ragdoll.boundSkeleton === skeleton &&
            ragdoll.boundBodyCount == ragdoll.boneBodies.size && ragdoll.jointBindings.isNotEmpty()) return ragdoll.jointBindings
        val names = IdentityHashMap<Any, String>().apply { ragdoll.boneBodies.forEach { (name, body) -> put(body, name) } }
        fun index(name: String?) = name?.let { skeleton.getBoneByName(it)?.index }?.takeIf { it in 0 until skeleton.boneCount }
        fun offset(name: String) = (ragdoll.bodyOffsets[name] ?: Matrix4f()).getNormalizedRotation(Quaternionf())
        ragdoll.jointBindings = ragdoll.joints.mapIndexedNotNull { i, joint ->
            val cone = joint as? ConeTwistConstraint3D ?: return@mapIndexedNotNull null
            val nameA = names[cone.bodyA] ?: return@mapIndexedNotNull null
            val nameB = names[cone.bodyB] ?: return@mapIndexedNotNull null
            val a = index(nameA) ?: return@mapIndexedNotNull null
            val b = index(nameB) ?: return@mapIndexedNotNull null
            RagdollComponent.JointBinding(i, a, b, offset(nameA), offset(nameB), Matrix3f(cone.rotA), Matrix3f(cone.rotB))
        }.toTypedArray()
        ragdoll.boundJointCount = ragdoll.joints.size
        return ragdoll.jointBindings
    }

    /** [parent] null means the skeleton root (identity parent). */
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
