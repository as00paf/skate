package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import org.joml.Quaternionf
import org.joml.Vector3f

/** The clip track that moves what the character rides: a skateboard that is flipped by the feet that flip it. */
const val MOUNT_TRACK = "Mount"

/** From where the mount rests under its rider: metres and a turn in the rider's heading frame (+Y up, +Z ahead). */
class MountPose {
    val position = Vector3f()
    val rotation = Quaternionf()

    fun set(other: MountPose) {
        position.set(other.position)
        rotation.set(other.rotation)
    }

    /** Left and right swapped. */
    fun mirror() {
        position.x = -position.x
        rotation.set(rotation.x, -rotation.y, -rotation.z, rotation.w)
    }

    /**
     * This pose at [weight] over [from] at [fromWeight], [progress] of the way between them. A side with no pose has a
     * weight of 0 and does not pull. Returns how much of the result is a clip's.
     */
    fun crossfade(from: MountPose, fromWeight: Float, weight: Float, progress: Float): Float {
        val old = fromWeight * (1f - progress)
        val total = old + weight * progress
        if (total <= 0f) return 0f
        val share = old / total
        position.lerp(from.position, share)
        rotation.slerp(from.rotation, share)
        return total
    }
}

/** Null for a clip without a [MOUNT_TRACK]. */
internal fun mountTrackOf(animation: Animation): ((Float, MountPose) -> Unit)? {
    val channels = animation.channels.filter { it.targetNodeName == MOUNT_TRACK && it.sampler.times.isNotEmpty() }
    if (channels.isEmpty()) return null
    val nextKey = Quaternionf()
    return { time, out ->
        for (channel in channels) when (channel.path) {
            AnimationPath.TRANSLATION -> channel.sampler.sampleVector3f(time, out.position)
            AnimationPath.ROTATION -> channel.sampler.sampleQuaternionf(time, out.rotation, nextKey)
            AnimationPath.SCALE -> Unit
        }
    }
}
