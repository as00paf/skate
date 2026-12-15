package com.pafoid.skate.engine.assets.data.models.animations

import com.pafoid.skate.engine.animation.WarpWindow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap

@Serializable
class Animation(
    var name: String,
    @Transient val channels: List<AnimationChannel> = emptyList(),
    var duration: Float,
    var path: String,
    /** One value (0..1) per key; the animation system multiplies them into the chain's weight while the clip plays. */
    @Transient val ikWeights: Map<String, AnimationSampler> = emptyMap(),
    /**
     * Metres in model space, relative to the first key. Clips played in place (FBX: the hips translation is stripped from
     * [channels]) keep the authored movement here for root motion.
     */
    @Transient val rootOffsets: AnimationSampler? = null,
    @Transient val rootOffsetsBone: String = "",
    @Transient val warpWindows: List<WarpWindow> = emptyList(),
) {
    fun ikWeight(chain: String, time: Float): Float? {
        val sampler = ikWeights[chain] ?: return null
        val out = FloatArray(1)
        sampler.sample(if (duration > 0f) time % duration else time, out)
        return out[0].coerceIn(0f, 1f)
    }

    /** [channels] by target bone, grouped once: they never change after loading. Delegated, so never serialized. */
    private val channelsByBone: List<Pair<String, List<AnimationChannel>>> by lazy {
        channels.groupBy { it.targetNodeName }.toList()
    }

    /** Per skeleton, the bone each group of [channelsByBone] targets: a name search per bone per frame added up. */
    @Transient
    private val boundBones = WeakHashMap<Skeleton, Array<Bone?>>()

    private fun bone(skeleton: Skeleton, group: Int, name: String): Bone? {
        val bound = boundBones.getOrPut(skeleton) { arrayOfNulls(channelsByBone.size) }
        val cached = bound[group]
        // Still that skeleton's bone of that name (bones can be renamed or replaced in the editor)
        if (cached != null && cached.name == name && skeleton.bones.getOrNull(cached.index) === cached) return cached
        return skeleton.getBoneByName(name).also { bound[group] = it }
    }

    fun update(time: Float, skeleton: Skeleton) {
        val loopTime = time % duration

        val groups = channelsByBone
        for (group in groups.indices) {
            val (boneName, boneChannels) = groups[group]
            val bone = bone(skeleton, group, boneName) ?: continue

            val pos = Vector3f()
            val rot = Quaternionf()
            val scale = Vector3f()

            bone.localTransform.getTranslation(pos)
            bone.localTransform.getUnnormalizedRotation(rot)
            bone.localTransform.getScale(scale)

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

