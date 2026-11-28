package com.pafoid.skate.engine.assets.data.models.animations

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f

@Serializable
data class SkeletonPose(
    val skeleton: Skeleton
) {
    /** Runtime pose (ANI-35): not saved; rebuilt at the bind pose on load. */
    @Transient
    val localTransforms: Array<@Contextual Matrix4f> = Array(skeleton.boneCount) { Matrix4f() }
    @Transient
    val globalTransforms: Array<@Contextual Matrix4f> = Array(skeleton.boneCount) { Matrix4f() }

    init {
        // Initialize with bind pose
        populateBindPose(skeleton.rootBone)
    }

    fun reset() {
        localTransforms.forEach { it.set(Matrix4f()) }
        globalTransforms.forEach { it.set(Matrix4f()) }
        populateBindPose(skeleton.rootBone)
    }

    private fun populateBindPose(bone: Bone) {
        if (bone.index in 0 until skeleton.boneCount) {
            localTransforms[bone.index].set(bone.bindLocalTransform)
        }
        for (child in bone.children) {
            populateBindPose(child)
        }
    }
}