package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.loaders.BoneNameMapper
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import org.joml.Quaternionf
import org.lwjgl.assimp.AIAnimation
import org.lwjgl.assimp.AINodeAnim
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.Assimp.AI_DOUBLE
import org.lwjgl.assimp.Assimp.AI_FLOAT
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_LimitBoneWeights
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Assimp flags for animation files (memory and disk). */
const val ANIMATION_IMPORT_FLAGS = aiProcess_Triangulate or aiProcess_JoinIdenticalVertices or aiProcess_LimitBoneWeights

/**
 * Clip name from a file path: the file name without its extension, with either separator
 * (`...\\animations\\falling idle.fbx` -> `falling idle`). Controllers refer to clips by this name.
 * `Board@Ollie.glb`, one action exported from a `.blend`, is the clip `Ollie`.
 */
fun clipName(path: String): String {
    val base = path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
    return base.substringAfter('@').ifEmpty { base }
}

class AnimationLoader {

    fun loadAnimations(data: ByteBuffer, path: String): List<Animation> {
        if (SkAnimFormat.isSkAnim(path)) {
            val bytes = ByteArray(data.remaining()).also { data.duplicate().get(it) }
            return listOf(SkAnimFormat.toAnimation(SkAnimFormat.decode(bytes.toString(Charsets.UTF_8)), path))
        }
        // The path's extension is the format hint (an empty hint fails on files Assimp can't sniff).
        val scene = AssimpLoader.importFromMemory(data, path, ANIMATION_IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading animations $path: " + aiGetErrorString())

        return loadAnimations(scene, path)
    }

    fun loadAnimations(path: String): List<Animation> {
        if (SkAnimFormat.isSkAnim(path)) {
            return listOf(SkAnimFormat.toAnimation(SkAnimFormat.decode(File(path).readText(Charsets.UTF_8)), path))
        }
        val scene = aiImportFile(path, ANIMATION_IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading animations: " + aiGetErrorString())

        return loadAnimations(scene, path)
    }

    private fun loadAnimations(scene: AIScene, path: String): List<Animation> {
        val name = clipName(path)
        val animations = mutableListOf<Animation>()
        val sceneAnimations = scene.mAnimations() ?: throw Error("No animation found in animation file")

        val aiAnimInfo =
            getAnimInfo(AIAnimation.create(sceneAnimations.get(0)))

        val metres = metresPerUnit(scene, path)
        for (i in 0 until scene.mNumAnimations()) {
            val aiAnim = AIAnimation.create(sceneAnimations.get(i))
            animations.add(processAnimation(path, name, aiAnim, aiAnimInfo, metres))
        }

        aiReleaseImport(scene)
        return animations
    }

    private fun getAnimInfo(aiAnim: AIAnimation): AiAnimationInfo {
        var isRoot = false
        var i = 0
        var aiChannel: AINodeAnim? = null
        while (!isRoot && i < aiAnim.mNumChannels()) {
            val animationChannels = aiAnim.mChannels() ?: continue
            // Every channel in turn until the hips (this read only channel 1, so clips listing the hips elsewhere failed: ANI-48).
            aiChannel = AINodeAnim.create(animationChannels.get(i))
            val originalName = aiChannel.mNodeName().dataString()
            val nodeName = BoneNameMapper.map(originalName)
            isRoot = nodeName.equals("Hips", ignoreCase = true)

            i++
        }

        if (aiChannel == null || !isRoot) throw Error("Could not get anim info")

        val firstPosY = aiChannel.mPositionKeys()?.get(0)?.mValue()?.y() ?: 0f

        return AiAnimationInfo(
            0f,
            firstPosY,
        )
    }

    data class AiAnimationInfo(
        val scale: Float = 1.0f,
        val hipsOffset: Float = 0f,
    )

    fun processAnimation(
        filePath: String,
        name: String,
        aiAnim: AIAnimation,
        info: AiAnimationInfo,
        /** Metres per file unit, for the root motion offsets. */
        metresPerUnit: Float = 1f,
    ): Animation {
        val duration = aiAnim.mDuration().toFloat()
        val ticksPerSecond = if (aiAnim.mTicksPerSecond() != 0.0) aiAnim.mTicksPerSecond().toFloat() else 60f
        val durationInSeconds = duration / ticksPerSecond

        val channels = mutableListOf<AnimationChannel>()
        var rootOffsets: AnimationSampler? = null
        var rootOffsetsBone = ""
        for (i in 0 until aiAnim.mNumChannels()) {
            val animationChannels = aiAnim.mChannels() ?: continue
            val aiChannel = AINodeAnim.create(animationChannels.get(i))
            val originalName = aiChannel.mNodeName().dataString()
            val nodeName = BoneNameMapper.map(originalName)
            val isRoot = nodeName.equals("Hips", ignoreCase = true)

            // Root bones keep only their vertical translation so clips play in place.
            if (aiChannel.mNumPositionKeys() > 0) {
                val times = FloatArray(aiChannel.mNumPositionKeys())
                val values = FloatArray(aiChannel.mNumPositionKeys() * 3)

                for (k in 0 until aiChannel.mNumPositionKeys()) {
                    val key = aiChannel.mPositionKeys()?.get(k) ?: continue
                    times[k] = key.mTime().toFloat() / ticksPerSecond

                    values[k * 3] = if (isRoot) 0f else key.mValue().x() * info.scale
                    values[k * 3 + 1] =
                        if (isRoot) (key.mValue().y() * info.scale) - (info.hipsOffset * info.scale) else 0f
                    values[k * 3 + 2] = if (isRoot) 0f else key.mValue().z() * info.scale
                }
                // The authored hips movement, kept aside for root motion (ANI-45) while the pose stays in place.
                if (isRoot) rootOffsets(aiChannel, ticksPerSecond, metresPerUnit)?.let { rootOffsets = it; rootOffsetsBone = nodeName }

                channels.add(
                    AnimationChannel(
                        AnimationSampler(times, values, InterpolationType.LINEAR, 3),
                        nodeName,
                        AnimationPath.TRANSLATION
                    )
                )
            }

            if (aiChannel.mNumRotationKeys() > 0) {
                val times = FloatArray(aiChannel.mNumRotationKeys())
                val values = FloatArray(aiChannel.mNumRotationKeys() * 4)
                for (k in 0 until aiChannel.mNumRotationKeys()) {
                    val keys = aiChannel.mRotationKeys() ?: continue
                    val key = keys.get(k)
                    times[k] = key.mTime().toFloat() / ticksPerSecond

                    val q = Quaternionf(key.mValue().x(), key.mValue().y(), key.mValue().z(), key.mValue().w())

                    values[k * 4] = q.x
                    values[k * 4 + 1] = q.y
                    values[k * 4 + 2] = q.z
                    values[k * 4 + 3] = q.w
                }
                val sampler = AnimationSampler(times, values, InterpolationType.LINEAR, 4)
                channels.add(
                    AnimationChannel(
                        sampler, nodeName, AnimationPath.ROTATION,
                    )
                )
            }

            if (aiChannel.mNumScalingKeys() > 0) {
                val times = FloatArray(aiChannel.mNumScalingKeys())
                val values = FloatArray(aiChannel.mNumScalingKeys() * 3)
                for (k in 0 until aiChannel.mNumScalingKeys()) {
                    val keys = aiChannel.mScalingKeys() ?: continue
                    val key = keys.get(k)
                    times[k] = key.mTime().toFloat() / ticksPerSecond
                    values[k * 3] = key.mValue().x()
                    values[k * 3 + 1] = key.mValue().y()
                    values[k * 3 + 2] = key.mValue().z()
                }
                val sampler = AnimationSampler(times, values, InterpolationType.LINEAR, 3)
                channels.add(AnimationChannel(sampler, nodeName, AnimationPath.SCALE))
            }
        }

        return Animation(name, channels, durationInSeconds, filePath, rootOffsets = rootOffsets, rootOffsetsBone = rootOffsetsBone)
    }

    /**
     * Metres per file unit: the FBX `UnitScaleFactor` (centimetres per unit) over 100. Without it, FBX files are taken
     * as centimetres (Mixamo) and other formats as metres.
     */
    private fun metresPerUnit(scene: AIScene, path: String): Float {
        val fallback = if (path.endsWith(".fbx", ignoreCase = true)) 0.01f else 1f
        val meta = scene.mMetaData() ?: return fallback
        val keys = meta.mKeys()
        val values = meta.mValues()
        for (i in 0 until meta.mNumProperties()) {
            if (keys.get(i).dataString() != "UnitScaleFactor") continue
            val entry = values.get(i)
            val factor = when (entry.mType()) {
                AI_FLOAT -> entry.mData(4)?.order(ByteOrder.nativeOrder())?.getFloat(0)
                AI_DOUBLE -> entry.mData(8)?.order(ByteOrder.nativeOrder())?.getDouble(0)?.toFloat()
                else -> null
            }
            return factor?.takeIf { it > 0f && it.isFinite() }?.let { it / 100f } ?: fallback
        }
        return fallback
    }

    /** [channel]'s position keys minus the first one, in metres ([metres] per file unit); null when it never moves. */
    private fun rootOffsets(channel: AINodeAnim, ticksPerSecond: Float, metres: Float): AnimationSampler? {
        val count = channel.mNumPositionKeys()
        val keys = channel.mPositionKeys() ?: return null
        if (count < 2) return null
        val first = keys.get(0).mValue()
        val x0 = first.x(); val y0 = first.y(); val z0 = first.z()
        val times = FloatArray(count)
        val values = FloatArray(count * 3)
        var moves = false
        for (k in 0 until count) {
            val key = keys.get(k)
            times[k] = key.mTime().toFloat() / ticksPerSecond
            values[k * 3] = (key.mValue().x() - x0) * metres
            values[k * 3 + 1] = (key.mValue().y() - y0) * metres
            values[k * 3 + 2] = (key.mValue().z() - z0) * metres
            if (values[k * 3] != 0f || values[k * 3 + 1] != 0f || values[k * 3 + 2] != 0f) moves = true
        }
        return if (moves) AnimationSampler(times, values, InterpolationType.LINEAR, 3) else null
    }
}
