package com.pafoid.skate.engine.assets.data.models.animations

import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.WarpWindow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap

@Serializable
@Suppress("LongParameterList")
class Animation(
    var name: String,
    @Transient val channels: List<AnimationChannel> = emptyList(),
    /** Read from [path]; not saved. */
    @Transient var duration: Float = 0f,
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
    @Transient val marks: List<ClipMark> = emptyList(),
) {
    fun ikWeight(chain: String, time: Float): Float? {
        val sampler = ikWeights[chain] ?: return null
        val out = FloatArray(1)
        sampler.sample(if (duration > 0f) time % duration else time, out)
        return out[0].coerceIn(0f, 1f)
    }

    /**
     * [channels] by target bone, grouped once: they never change after loading. Each group knows which of the bone's
     * translation, rotation and scale its channels write, so only the others are read back from the bone's matrix.
     */
    private class BoneGroup(val boneName: String, val channels: Array<AnimationChannel>) {
        val writesTranslation = writes(AnimationPath.TRANSLATION)
        val writesRotation = writes(AnimationPath.ROTATION)
        val writesScale = writes(AnimationPath.SCALE)

        private fun writes(path: AnimationPath) = channels.any { it.path == path && it.sampler.times.isNotEmpty() }
    }

    /** Delegated, so never serialized. */
    private val channelsByBone: Array<BoneGroup> by lazy {
        channels.groupBy { it.targetNodeName }
            .map { (name, group) -> BoneGroup(name, group.toTypedArray()) }
            .toTypedArray()
    }

    /** Per skeleton, the bone each group of [channelsByBone] targets: a name search per bone per frame added up. */
    @Transient
    private val boundBones = WeakHashMap<Skeleton, Array<Bone?>>()

    private fun bone(skeleton: Skeleton, bound: Array<Bone?>, group: Int, name: String): Bone? {
        val cached = bound[group]
        if (cached != null && skeleton.bones.getOrNull(cached.index) === cached) return cached
        return skeleton.getBoneByName(name).also { bound[group] = it }
    }

    /**
     * Writes each animated bone's `localTransform = bindLocal * TRS(channels)`; a missing channel keeps that component.
     */
    fun update(time: Float, skeleton: Skeleton) {
        val loopTime = time % duration

        val groups = channelsByBone
        if (groups.isEmpty()) return
        val bound = boundBones.getOrPut(skeleton) { arrayOfNulls(groups.size) }
        val pos = Vector3f()
        val rot = Quaternionf()
        val scale = Vector3f()
        val nextKey = Quaternionf()
        val animatedLocal = Matrix4f()
        for (group in groups.indices) {
            val g = groups[group]
            val bone = bone(skeleton, bound, group, g.boneName) ?: continue
            val local = bone.localTransform

            if (!g.writesTranslation) local.getTranslation(pos)
            if (!g.writesRotation) local.getUnnormalizedRotation(rot)
            if (!g.writesScale) local.getScale(scale)

            for (channel in g.channels) {
                when (channel.path) {
                    AnimationPath.TRANSLATION -> channel.sampler.sampleVector3f(loopTime, pos)
                    AnimationPath.ROTATION -> channel.sampler.sampleQuaternionf(loopTime, rot, nextKey)
                    AnimationPath.SCALE -> channel.sampler.sampleVector3f(loopTime, scale)
                }
            }

            bone.bindLocalTransform.mul(animatedLocal.translationRotateScale(pos, rot, scale), local)
        }
    }

}

