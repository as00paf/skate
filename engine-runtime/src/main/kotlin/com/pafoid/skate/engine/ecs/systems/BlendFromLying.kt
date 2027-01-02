package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.RagdollBlend
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.acos
import kotlin.math.sin

/** The topmost bones in world space, the others from the bone above, so the body can move while they blend. */
internal fun RagdollBlend.keep(pose: SkeletonPose, bone: Bone, above: Matrix4f?, goWorld: Matrix4f) {
    val global = pose.globalTransforms.getOrNull(bone.index)
    if (global != null) {
        lay[bone.index] = if (above == null) Matrix4f(goWorld).mul(global) else Matrix4f(above).invert().mul(global)
    }
    for (child in bone.children) keep(pose, child, global ?: above, goWorld)
}

/** Writes the globals of [pose] [share] of the way from [blend] to the animation. */
internal class BlendFromLying(
    private val blend: RagdollBlend,
    private val pose: SkeletonPose,
    private val toModel: Matrix4f,
    private val share: Float,
) {
    /** [above] null: no bone of the skin is above [bone], only the nodes of [node]. */
    fun apply(bone: Bone, above: Matrix4f?, node: Matrix4f = Matrix4f()) {
        val global = pose.globalTransforms.getOrNull(bone.index)
        val lay = blend.lay.getOrNull(bone.index)
        if (global == null || lay == null) {
            val here = Matrix4f(node).mul(bone.localTransform)
            for (child in bone.children) apply(child, above, here)
            return
        }
        val animated = pose.localTransforms[bone.index]
        if (above == null) {
            global.set(between(bone, Matrix4f(toModel).mul(lay), Matrix4f(node).mul(animated)))
        } else {
            above.mul(between(bone, lay, animated), global)
        }
        for (child in bone.children) apply(child, global)
    }

    private fun between(bone: Bone, from: Matrix4f, to: Matrix4f): Matrix4f {
        val start = from.getUnnormalizedRotation(Quaternionf()).normalize()
        val end = to.getUnnormalizedRotation(Quaternionf()).normalize()
        if ((blend.towards[bone.index] ?: start).dot(end) < 0f) end.mul(-1f)
        blend.towards[bone.index] = end
        val turn = sameWayRound(start, end)
        val place = from.getTranslation(Vector3f()).lerp(to.getTranslation(Vector3f()), share)
        return Matrix4f().translationRotateScale(place, turn, to.getScale(Vector3f()))
    }

    /** Not by the shortest way: that changes sides when a limb that moves comes to lie opposite. */
    private fun sameWayRound(start: Quaternionf, end: Quaternionf): Quaternionf {
        val angle = acos(start.dot(end).coerceIn(-1f, 1f))
        val whole = sin(angle)
        if (whole < STRAIGHT) return start.slerp(end, share)
        val (a, b) = sin((1f - share) * angle) / whole to sin(share * angle) / whole
        return Quaternionf(
            start.x * a + end.x * b, start.y * a + end.y * b, start.z * a + end.z * b, start.w * a + end.w * b,
        ).normalize()
    }

    private companion object {
        const val STRAIGHT = 1e-3f
    }
}
