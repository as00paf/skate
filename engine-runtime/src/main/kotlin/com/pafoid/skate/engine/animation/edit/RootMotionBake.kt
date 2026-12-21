package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Clips loaded in place (FBX) keep their root movement aside as `Animation.rootOffsets`; an editable `.skanim` copy
 * needs it in its keys, so root motion and warping have something to extract and bend.
 */
object RootMotionBake {
    /** Null when the clip has no offsets or the skeleton lacks the bone. The bone's local is `bindLocal · T(channel)`. */
    fun track(animation: Animation, skeleton: Skeleton, fps: Float = 30f): SkTrack? {
        val offsets = animation.rootOffsets ?: return null
        val root = RootBone.resolve(skeleton, animation.rootOffsetsBone) ?: return null
        val toChannel = Matrix3f().set(root.parentModel).mul(Matrix3f().set(root.bindLocal)).invert()
        val count = (animation.duration * fps).toInt().coerceAtLeast(1)
        val keys = (0..count).map { i ->
            val t = animation.duration * i / count
            val v = Vector3f()
            offsets.sampleVector3f(t, v)
            toChannel.transform(v)
            SkKey(t, listOf(v.x, v.y, v.z))
        }
        return SkTrack(root.name, AnimationPath.TRANSLATION, InterpolationType.LINEAR, keys)
    }

    /**
     * For a clip played in place: the hips sit lower by a constant (added to the clip's own hips translation), so the
     * lowest of [feet] at [at] seconds is at its bind height, on the model's floor. Null when the skeleton lacks the
     * hips or every foot.
     */
    fun groundedHipsTrack(animation: Animation, skeleton: Skeleton, feet: List<String>, at: Float = 0f): SkTrack? {
        val root = RootBone.resolve(skeleton, animation.rootOffsetsBone)
        val indices = feet.mapNotNull { skeleton.getBoneByName(it)?.index }
        if (root == null || indices.isEmpty()) return null
        val parents = IkPass.parentsOf(skeleton)
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        fun lowest(bind: Boolean): Float {
            for (bone in skeleton.getAllBones()) {
                if (bone.index !in locals.indices) continue
                locals[bone.index].set(if (bind) bone.bindLocalTransform else bone.localTransform)
            }
            return indices.minOf { IkSolvers.globalOf(parents, locals, it).m31() }
        }
        val bindHeight = lowest(bind = true)
        animation.update(at, skeleton)
        val drop = bindHeight - lowest(bind = false)
        val toChannel = Matrix3f().set(root.parentModel).mul(Matrix3f().set(root.bindLocal)).invert()
        val v = toChannel.transform(Vector3f(0f, drop, 0f))
        val own = animation.channels
            .firstOrNull { it.targetNodeName == root.name && it.path == AnimationPath.TRANSLATION }?.sampler
        val keys = if (own == null || own.times.isEmpty()) {
            listOf(0f, animation.duration).map { SkKey(it, listOf(v.x, v.y, v.z)) }
        } else {
            own.times.indices.map { k -> SkKey(own.times[k], List(3) { own.values[k * 3 + it] + v[it] }) }
        }
        return SkTrack(root.name, AnimationPath.TRANSLATION, InterpolationType.LINEAR, keys)
    }

    /** Unchanged when the skeleton lacks the bones. */
    fun groundHips(clip: SkClip, animation: Animation, skeleton: Skeleton, feet: List<String>, at: Float = 0f): SkClip =
        groundedHipsTrack(animation, skeleton, feet, at)?.let { clip.withTrack(it) } ?: clip

    /** Unchanged when there are no offsets. */
    fun bake(clip: SkClip, animation: Animation, skeleton: Skeleton): SkClip =
        track(animation, skeleton, clip.fps)?.let { clip.withTrack(it) } ?: clip
}
