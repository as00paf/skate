package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.edit.ClipRig
import com.pafoid.skate.engine.animation.edit.RigMirror
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f

/** Swaps the left and right of poses of one [skeleton]. */
class PoseMirror(private val skeleton: Skeleton) {
    private val mirror = RigMirror(ClipRig(skeleton))
    private val from = Array(skeleton.boneCount) { Matrix4f() }
    private val to = Array(skeleton.boneCount) { Matrix4f() }

    fun apply(pose: Pose) {
        for (i in from.indices) pose.toMatrix(i, from[i])
        mirror.apply(from, to)
        for (i in to.indices) pose.setBone(i, to[i])
    }

    /** The pose the bones of the skeleton hold now. */
    internal fun applyToBones() {
        for (i in from.indices) skeleton.bones[i]?.let { from[i].set(it.localTransform) }
        mirror.apply(from, to)
        for (i in to.indices) skeleton.bones[i]?.localTransform?.set(to[i])
    }

    internal fun isOf(other: Skeleton): Boolean = skeleton === other
}
