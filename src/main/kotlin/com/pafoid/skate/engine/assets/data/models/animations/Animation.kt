package com.pafoid.skate.engine.assets.data.models.animations

import com.pafoid.skate.engine.animation.WarpWindow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Represents a single animation clip containing multiple channels (TRS tracks).
 */
@Serializable
class Animation(
    var name: String,
    @Transient val channels: List<AnimationChannel> = emptyList(),
    var duration: Float,
    var path: String,
    /**
     * IK weight curves by `IkSetup` chain name (one value per key, 0..1), from a `.skanim` clip (ANI-32). The animation
     * system multiplies them into the chain's weight while the clip plays.
     */
    @Transient val ikWeights: Map<String, AnimationSampler> = emptyMap(),
    /**
     * The movement of the bone [rootOffsetsBone] as authored, in metres in model space and relative to the first key
     * (ANI-45). Clips whose loader plays them in place (FBX: the hips translation is stripped from [channels]) keep it
     * here for root motion. Null when the clip has none.
     */
    @Transient val rootOffsets: AnimationSampler? = null,
    @Transient val rootOffsetsBone: String = "",
    /** Warp windows in clip seconds (ANI-47), from a `.skanim` clip. */
    @Transient val warpWindows: List<WarpWindow> = emptyList(),
) {
    /** The clip's IK weight for [chain] at [time] seconds (wrapped like [update]), or null when it has no curve for it. */
    fun ikWeight(chain: String, time: Float): Float? {
        val sampler = ikWeights[chain] ?: return null
        val out = FloatArray(1)
        sampler.sample(if (duration > 0f) time % duration else time, out)
        return out[0].coerceIn(0f, 1f)
    }

    /**
     * Updates the [skeleton] based on the specified [time].
     */
    fun update(time: Float, skeleton: Skeleton) {
        val loopTime = time % duration

        // Group channels by bone to process all channels for each bone together
        val channelsByBone = channels.groupBy { it.targetNodeName }

        for ((boneName, boneChannels) in channelsByBone) {
            val bone = skeleton.getBoneByName(boneName) ?: continue

            // Start with the bind pose transform
            val pos = Vector3f()
            val rot = Quaternionf()
            val scale = Vector3f()  // Default to identity scale

            // Read current state (though it will be overwritten by bindLocalTransform)
            bone.localTransform.getTranslation(pos)
            bone.localTransform.getUnnormalizedRotation(rot)
            bone.localTransform.getScale(scale)  // Get the current scale from bind pose

            // Process each channel for this bone
            for (channel in boneChannels) {
                when (channel.path) {
                    AnimationPath.TRANSLATION -> channel.sampler.sampleVector3f(loopTime, pos)
                    AnimationPath.ROTATION -> channel.sampler.sampleQuaternionf(loopTime, rot)
                    AnimationPath.SCALE -> channel.sampler.sampleVector3f(loopTime, scale)
                }
            }

            val animatedLocal = Matrix4f()
            animatedLocal.translationRotateScale(pos, rot, scale)

            bone.localTransform
                .set(bone.bindLocalTransform)
                .mul(animatedLocal)

        }
    }

}

