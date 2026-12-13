package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import org.joml.Matrix4f

object SkeletonMath {
    fun computeGlobalTransforms(rootBone: Bone, localTransforms: Array<Matrix4f>, globalTransforms: Array<Matrix4f>) {
        computeGlobalTransformsRecursive(rootBone, Matrix4f(), localTransforms, globalTransforms)
    }

    /** Also writes [Bone.worldTransform]. */
    private fun computeGlobalTransformsRecursive(
        bone: Bone,
        parentTransform: Matrix4f,
        localTransforms: Array<Matrix4f>,
        globalTransforms: Array<Matrix4f>
    ) {
        val boneLocalTransform = if (bone.index >= 0 && bone.index < localTransforms.size) {
            localTransforms[bone.index]
        } else {
            bone.localTransform
        }

        parentTransform.mul(boneLocalTransform, bone.worldTransform)

        if (bone.index >= 0 && bone.index < globalTransforms.size) {
            globalTransforms[bone.index].set(bone.worldTransform)
        }

        for (child in bone.children) {
            computeGlobalTransformsRecursive(child, bone.worldTransform, localTransforms, globalTransforms)
        }
    }

    fun buildSkinMatrices(pose: SkeletonPose, outPalette: Array<Matrix4f>) {
        val skeleton = pose.skeleton
        computeGlobalTransforms(skeleton.rootBone, pose.localTransforms, pose.globalTransforms)
        buildSkinMatricesFromGlobal(pose, outPalette)
    }

    /** Uses the pose's existing global transforms, when something else drives them (a ragdoll). */
    fun buildSkinMatricesFromGlobal(pose: SkeletonPose, outPalette: Array<Matrix4f>) {
        val skeleton = pose.skeleton
        val boneCount = minOf(skeleton.boneCount, outPalette.size)

        for (i in 0 until boneCount) {
            val bone = skeleton.bones[i]
            if (bone != null) {
                pose.globalTransforms[i].mul(bone.inverseBindMatrix, outPalette[i])
            } else {
                outPalette[i].identity()
            }
        }
    }

    fun resetToBindPose(pose: SkeletonPose) {
        for (i in 0 until pose.skeleton.boneCount) {
            val bone = pose.skeleton.bones[i]
            if (bone != null) {
                pose.localTransforms[i].set(bone.bindLocalTransform)
            }
        }
    }
}