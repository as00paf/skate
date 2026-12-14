package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix3f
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

    /** Unchanged when there are no offsets. */
    fun bake(clip: SkClip, animation: Animation, skeleton: Skeleton): SkClip =
        track(animation, skeleton, clip.fps)?.let { clip.withTrack(it) } ?: clip
}
