package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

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

    /** Seen from behind: half a turn about the up axis. */
    fun halfTurn() {
        position.set(-position.x, position.y, -position.z)
        rotation.set(-rotation.x, rotation.y, -rotation.z, rotation.w)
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
        rotation.slerp(sameBoard(from.rotation, rotation, Quaternionf()), share)
        return total
    }

    companion object {
        /** How much nearer the other end has to be. */
        private const val CLEARLY = 0.1f

        /**
         * A board looks the same from both ends: [rotation], or half a turn from it when that is clearly nearer to
         * [near], so a board that was turned half round does not turn back in a crossfade. [out] may be [rotation].
         */
        fun sameBoard(rotation: Quaternionf, near: Quaternionf, out: Quaternionf): Quaternionf {
            val asItIs = abs(rotation.dot(near))
            val turned = Quaternionf(rotation).rotateY(Math.PI.toFloat())
            return out.set(if (abs(turned.dot(near)) > asItIs + CLEARLY) turned else rotation)
        }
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
