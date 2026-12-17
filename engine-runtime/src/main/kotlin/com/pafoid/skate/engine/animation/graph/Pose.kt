package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Local-space TRS, one entry per bone index. */
class Pose(val boneCount: Int) {
    val translations = FloatArray(boneCount * 3)
    val rotations = FloatArray(boneCount * 4).also { for (i in 0 until boneCount) it[i * 4 + 3] = 1f }
    val scales = FloatArray(boneCount * 3).also { it.fill(1f) }

    fun set(other: Pose) {
        require(other.boneCount == boneCount) { "Pose bone count mismatch" }
        other.translations.copyInto(translations)
        other.rotations.copyInto(rotations)
        other.scales.copyInto(scales)
    }

    fun setBone(index: Int, local: Matrix4f) = setBone(index, local, Vector3f(), Quaternionf(), Vector3f())

    /** [t], [r] and [s] are scratch, so a loop over the bones allocates nothing. */
    fun setBone(index: Int, local: Matrix4f, t: Vector3f, r: Quaternionf, s: Vector3f) {
        local.getTranslation(t)
        local.getUnnormalizedRotation(r).normalize()
        local.getScale(s)
        translations[index * 3] = t.x; translations[index * 3 + 1] = t.y; translations[index * 3 + 2] = t.z
        rotations[index * 4] = r.x; rotations[index * 4 + 1] = r.y; rotations[index * 4 + 2] = r.z; rotations[index * 4 + 3] = r.w
        scales[index * 3] = s.x; scales[index * 3 + 1] = s.y; scales[index * 3 + 2] = s.z
    }

    /** Every bone of [skeleton] below [boneCount], from its [Bone.localTransform] or, with [bind], its bind pose. */
    fun setBones(skeleton: Skeleton, bind: Boolean = false) {
        val t = Vector3f()
        val r = Quaternionf()
        val s = Vector3f()
        for (bone in skeleton.bones) {
            if (bone == null || bone.index >= boneCount) continue
            setBone(bone.index, if (bind) bone.bindLocalTransform else bone.localTransform, t, r, s)
        }
    }

    fun toMatrix(index: Int, out: Matrix4f): Matrix4f = out.translationRotateScale(
        translations[index * 3], translations[index * 3 + 1], translations[index * 3 + 2],
        rotations[index * 4], rotations[index * 4 + 1], rotations[index * 4 + 2], rotations[index * 4 + 3],
        scales[index * 3], scales[index * 3 + 1], scales[index * 3 + 2]
    )
}

/** Each bone's weight is `w * mask[bone]`. */
fun blendPosesMasked(base: Pose, overlay: Pose, w: Float, mask: BoneMask, out: Pose) {
    require(base.boneCount == overlay.boneCount && base.boneCount == out.boneCount) { "Pose bone count mismatch" }
    val qa = Quaternionf()
    val qb = Quaternionf()
    for (i in 0 until base.boneCount) {
        val k = (w * mask.weight(i)).coerceIn(0f, 1f)
        for (c in 0 until 3) {
            val o = i * 3 + c
            out.translations[o] = base.translations[o] + (overlay.translations[o] - base.translations[o]) * k
            out.scales[o] = base.scales[o] + (overlay.scales[o] - base.scales[o]) * k
        }
        val o = i * 4
        qa.set(base.rotations[o], base.rotations[o + 1], base.rotations[o + 2], base.rotations[o + 3])
        qb.set(overlay.rotations[o], overlay.rotations[o + 1], overlay.rotations[o + 2], overlay.rotations[o + 3])
        if (k > 0f) qa.slerp(qb, k)
        out.rotations[o] = qa.x; out.rotations[o + 1] = qa.y; out.rotations[o + 2] = qa.z; out.rotations[o + 3] = qa.w
    }
}

/** Shortest-path slerp. [out] may alias [a] or [b]. */
fun blendPoses(a: Pose, b: Pose, w: Float, out: Pose) {
    require(a.boneCount == b.boneCount && a.boneCount == out.boneCount) { "Pose bone count mismatch" }
    val weight = w.coerceIn(0f, 1f)
    for (i in a.translations.indices) {
        out.translations[i] = a.translations[i] + (b.translations[i] - a.translations[i]) * weight
        out.scales[i] = a.scales[i] + (b.scales[i] - a.scales[i]) * weight
    }
    val qa = Quaternionf()
    val qb = Quaternionf()
    for (i in 0 until a.boneCount) {
        val o = i * 4
        qa.set(a.rotations[o], a.rotations[o + 1], a.rotations[o + 2], a.rotations[o + 3])
        qb.set(b.rotations[o], b.rotations[o + 1], b.rotations[o + 2], b.rotations[o + 3])
        qa.slerp(qb, weight)
        out.rotations[o] = qa.x; out.rotations[o + 1] = qa.y; out.rotations[o + 2] = qa.z; out.rotations[o + 3] = qa.w
    }
}
