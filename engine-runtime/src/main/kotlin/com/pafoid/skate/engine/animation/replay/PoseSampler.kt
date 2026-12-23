package com.pafoid.skate.engine.animation.replay

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.sqrt

/**
 * Turns a pose's model-space bone transforms (what the skin palette is built from, a ragdoll's included) into local
 * translation, rotation and scale per bone: local = inverse(parent global) x global. Nodes without a bone slot (an
 * armature root) keep their own local transform, as [com.pafoid.skate.engine.utils.SkeletonMath] does. No allocation
 * once the node stack is as deep as the deepest skeleton.
 */
internal class PoseSampler {
    private val nodeStack = ArrayList<Matrix4f>()
    private val inverse = Matrix4f()
    private val local = Matrix4f()
    private val translation = Vector3f()
    private val scale = Vector3f()
    private val rotation = Quaternionf()

    private var globals: Array<Matrix4f> = emptyArray()
    private var out = EMPTY
    private var base = 0
    private var boneCount = 0

    /** Writes the first [bones] bones of [pose] into [values] from [at], [POSE_BONE_STRIDE] floats each. */
    fun sample(pose: SkeletonPose, bones: Int, values: FloatArray, at: Int) {
        globals = pose.globalTransforms
        out = values
        base = at
        boneCount = bones
        val skeleton = pose.skeleton
        for (i in 0 until bones) if (skeleton.bones[i] == null) writeIdentity(at + i * POSE_BONE_STRIDE)
        visit(skeleton.rootBone, null, 0)
    }

    private fun visit(bone: Bone, parent: Matrix4f?, depth: Int) {
        val global: Matrix4f
        if (bone.index in 0 until boneCount) {
            global = globals[bone.index]
            if (parent == null) local.set(global) else inverse.set(parent).invert().mul(global, local)
            writeTrs(local, base + bone.index * POSE_BONE_STRIDE)
        } else {
            while (nodeStack.size <= depth) nodeStack.add(Matrix4f())
            global = nodeStack[depth]
            if (parent == null) global.set(bone.localTransform) else parent.mul(bone.localTransform, global)
        }
        val children = bone.children
        for (i in children.indices) visit(children[i], global, depth + 1)
    }

    private fun writeTrs(m: Matrix4f, at: Int) {
        m.getTranslation(translation)
        m.getScale(scale)
        m.getNormalizedRotation(rotation)
        out[at] = translation.x
        out[at + 1] = translation.y
        out[at + 2] = translation.z
        out[at + 3] = rotation.x
        out[at + 4] = rotation.y
        out[at + 5] = rotation.z
        out[at + 6] = rotation.w
        out[at + 7] = scale.x
        out[at + 8] = scale.y
        out[at + 9] = scale.z
    }

    private fun writeIdentity(at: Int) {
        out.fill(0f, at, at + POSE_BONE_STRIDE)
        out.fill(1f, at + 6, at + POSE_BONE_STRIDE)
    }
}

/**
 * Blends recorded bones: linear translation and scale, normalized-lerp rotation along the shorter arc. [from] and [to]
 * hold the values of the two poses.
 */
internal class BoneBlender {
    var from = EMPTY
    var to = EMPTY
    val out = FloatArray(POSE_BONE_STRIDE)

    /** Writes into [out] the bone between offset [a] in [from] and offset [b] in [to] at [t]. */
    fun blend(a: Int, b: Int, t: Float) {
        for (k in 0 until 3) out[k] = lerp(from[a + k], to[b + k], t)
        for (k in 7 until POSE_BONE_STRIDE) out[k] = lerp(from[a + k], to[b + k], t)
        var dot = 0f
        for (k in 3 until 7) dot += from[a + k] * to[b + k]
        val sign = if (dot < 0f) -1f else 1f
        var length = 0f
        for (k in 3 until 7) {
            val v = lerp(from[a + k], to[b + k] * sign, t)
            out[k] = v
            length += v * v
        }
        val inv = if (length > 0f) 1f / sqrt(length) else 1f
        for (k in 3 until 7) out[k] *= inv
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private val EMPTY = FloatArray(0)
