package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix3f
import org.joml.Vector3f

/**
 * Puts a clip's authored root movement back into its root bone's translation track (ANI-47). Clips loaded in place
 * (FBX) keep that movement aside as `Animation.rootOffsets`; an editable `.skanim` copy needs it in its keys, so root
 * motion and motion warping have something to extract and bend. With root motion off, the copy then plays the
 * movement as authored.
 */
object RootMotionBake {
    /**
     * [animation]'s root offsets as a translation track for its root bone on [skeleton], keyed at [fps]; null when the
     * clip has no offsets or the skeleton lacks the bone. The model-space metres are turned into the channel's space
     * (the bone's local is `bindLocal · T(channel)`).
     */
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

    /** [clip] with [animation]'s root offsets baked into its root track; unchanged when there are none. */
    fun bake(clip: SkClip, animation: Animation, skeleton: Skeleton): SkClip =
        track(animation, skeleton, clip.fps)?.let { clip.withTrack(it) } ?: clip
}
