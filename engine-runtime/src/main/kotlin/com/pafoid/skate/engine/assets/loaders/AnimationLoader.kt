package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import org.joml.Matrix3f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.lwjgl.assimp.AIAnimation
import org.lwjgl.assimp.AIMatrix4x4
import org.lwjgl.assimp.AINode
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

const val ANIMATION_IMPORT_FLAGS = aiProcess_Triangulate or aiProcess_JoinIdenticalVertices or aiProcess_LimitBoneWeights

/**
 * Controllers refer to the only clip of a file by this name. `Board@Ollie.glb`, one action exported from a `.blend`, is
 * the clip `Ollie`.
 * The clips of a file with several keep the names it gives them.
 */
fun clipName(path: String): String {
    val base = path.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
    return base.substringAfter('@').ifEmpty { base }
}

internal fun clipNames(path: String, inFile: List<String>): List<String> {
    if (inFile.size == 1) return listOf(clipName(path))
    val used = HashSet<String>()
    return inFile.map { given ->
        val base = given.trim().ifEmpty { clipName(path) }
        generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first(used::add)
    }
}

/** The clip called [name], else the first one: a file with a single clip needs no name. */
fun List<Animation>.named(name: String): Animation = firstOrNull { it.name == name } ?: first()

private fun basisOf(m: AIMatrix4x4) =
    Matrix3f(m.a1(), m.b1(), m.c1(), m.a2(), m.b2(), m.c2(), m.a3(), m.b3(), m.c3())

class AnimationLoader {

    fun loadAnimations(data: ByteBuffer, path: String): List<Animation> {
        if (SkAnimFormat.isSkAnim(path)) {
            val bytes = ByteArray(data.remaining()).also { data.duplicate().get(it) }
            return listOf(SkAnimFormat.toAnimation(SkAnimFormat.decode(bytes.toString(Charsets.UTF_8)), path))
        }
        val scene = AssimpLoader.importFromMemory(data, path, ANIMATION_IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading animations $path: " + aiGetErrorString())

        return try { fromScene(scene, path) } finally { aiReleaseImport(scene) }
    }

    fun loadAnimations(path: String): List<Animation> {
        if (SkAnimFormat.isSkAnim(path)) {
            return listOf(SkAnimFormat.toAnimation(SkAnimFormat.decode(File(path).readText(Charsets.UTF_8)), path))
        }
        val scene = aiImportFile(path, ANIMATION_IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading animations: " + aiGetErrorString())

        return try { fromScene(scene, path) } finally { aiReleaseImport(scene) }
    }

    /** Every clip of [scene], which stays the caller's to release; throws when it has none. */
    fun fromScene(scene: AIScene, path: String): List<Animation> {
        val sceneAnimations = scene.mAnimations() ?: throw Error("No animation found in animation file")
        val inFile = List(scene.mNumAnimations()) { AIAnimation.create(sceneAnimations.get(it)) }
        val names = clipNames(path, inFile.map { it.mName().dataString() })

        val metres = metresPerUnit(scene, path)
        val rests = if (AssimpLoader.isGltf(path)) nodeRests(scene.mRootNode()) else emptyMap()
        return inFile.zip(names) { clip, name ->
            processAnimation(name, path, clip, HipsRest.of(scene, clip), metres, rests)
        }
    }

    @Suppress("LongParameterList")
    private fun processAnimation(
        name: String,
        filePath: String,
        aiAnim: AIAnimation,
        hipsRest: HipsRest,
        metresPerUnit: Float,
        nodeRests: Map<String, NodeRest>,
    ): Animation {
        val ticksPerSecond = if (aiAnim.mTicksPerSecond() != 0.0) aiAnim.mTicksPerSecond().toFloat() else 60f
        val channels = mutableListOf<AnimationChannel>()
        var rootOffsets: AnimationSampler? = null
        var rootOffsetsBone = ""
        val animationChannels = aiAnim.mChannels()
        for (i in 0 until (if (animationChannels == null) 0 else aiAnim.mNumChannels())) {
            val aiChannel = AINodeAnim.create(requireNotNull(animationChannels).get(i))
            val sourceName = aiChannel.mNodeName().dataString()
            val nodeName = BoneNameMapper.map(sourceName)
            val nodeRest = nodeRests[sourceName] ?: NodeRest.NONE
            val isRoot = nodeName.equals("Hips", ignoreCase = true)

            if (aiChannel.mNumPositionKeys() > 0) {
                val firstY = aiChannel.mPositionKeys()?.get(0)?.mValue()?.y() ?: 0f
                val rest = if (isRoot) hipsRest.resolve(firstY) else null
                val sampler = translations(aiChannel, ticksPerSecond, rest, metresPerUnit)
                channels += AnimationChannel(sampler, nodeName, AnimationPath.TRANSLATION)
                val offsets = if (isRoot) rootOffsets(aiChannel, ticksPerSecond, metresPerUnit) else null
                if (offsets != null) {
                    rootOffsets = offsets
                    rootOffsetsBone = nodeName
                }
            }
            if (aiChannel.mNumRotationKeys() > 0) {
                val sampler = rotations(aiChannel, ticksPerSecond, nodeRest)
                channels += AnimationChannel(sampler, nodeName, AnimationPath.ROTATION)
            }
            if (aiChannel.mNumScalingKeys() > 0) {
                channels += AnimationChannel(scales(aiChannel, ticksPerSecond, nodeRest), nodeName, AnimationPath.SCALE)
            }
        }

        val seconds = aiAnim.mDuration().toFloat() / ticksPerSecond
        return Animation(
            name, channels, seconds, filePath,
            rootOffsets = rootOffsets, rootOffsetsBone = rootOffsetsBone,
        )
    }

    /**
     * Other bones keep their bind offsets (zero). The hips ([hips] set) keep their height in metres over the bind pose
     * (crouch, bob, jump); their sideways movement goes to `rootOffsets`, so the clip plays in place.
     */
    private fun translations(
        channel: AINodeAnim,
        ticksPerSecond: Float,
        hips: HipsRest?,
        metres: Float,
    ): AnimationSampler {
        val count = channel.mNumPositionKeys()
        val keys = channel.mPositionKeys()
        val times = FloatArray(count)
        val values = FloatArray(count * 3)
        val v = Vector3f()
        for (k in 0 until if (keys == null) 0 else count) {
            val key = requireNotNull(keys).get(k)
            times[k] = key.mTime().toFloat() / ticksPerSecond
            if (hips == null) continue
            hips.channel(key.mValue().y(), metres, v)
            values[k * 3] = v.x
            values[k * 3 + 1] = v.y
            values[k * 3 + 2] = v.z
        }
        return AnimationSampler(times, values, InterpolationType.LINEAR, 3)
    }

    private fun rotations(channel: AINodeAnim, ticksPerSecond: Float, rest: NodeRest): AnimationSampler {
        val count = channel.mNumRotationKeys()
        val keys = channel.mRotationKeys()
        val times = FloatArray(count)
        val values = FloatArray(count * 4)
        val turn = Quaternionf()
        for (k in 0 until if (keys == null) 0 else count) {
            val key = requireNotNull(keys).get(k)
            times[k] = key.mTime().toFloat() / ticksPerSecond
            val q = key.mValue()
            rest.relative(turn.set(q.x(), q.y(), q.z(), q.w()))
            values[k * 4] = turn.x
            values[k * 4 + 1] = turn.y
            values[k * 4 + 2] = turn.z
            values[k * 4 + 3] = turn.w
        }
        return AnimationSampler(times, values, InterpolationType.LINEAR, 4)
    }

    private fun scales(channel: AINodeAnim, ticksPerSecond: Float, rest: NodeRest): AnimationSampler {
        val count = channel.mNumScalingKeys()
        val keys = channel.mScalingKeys()
        val times = FloatArray(count)
        val values = FloatArray(count * 3)
        for (k in 0 until if (keys == null) 0 else count) {
            val key = requireNotNull(keys).get(k)
            times[k] = key.mTime().toFloat() / ticksPerSecond
            values[k * 3] = key.mValue().x() / rest.scale.x
            values[k * 3 + 1] = key.mValue().y() / rest.scale.y
            values[k * 3 + 2] = key.mValue().z() / rest.scale.z
        }
        return AnimationSampler(times, values, InterpolationType.LINEAR, 3)
    }

    private fun nodeRests(node: AINode?, out: MutableMap<String, NodeRest> = HashMap()): Map<String, NodeRest> {
        if (node == null) return out
        out.putIfAbsent(node.mName().dataString(), NodeRest.of(node))
        node.mChildren()?.let { children ->
            for (i in 0 until node.mNumChildren()) nodeRests(AINode.create(children.get(i)), out)
        }
        return out
    }

    /** The FBX `UnitScaleFactor` (centimetres per unit) over 100. Without it, FBX is taken as centimetres (Mixamo), others as metres. */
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

    /** Null when it never moves. */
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

    /**
     * A node's rest turn and scale. A glTF key replaces the node's whole local transform, rest included, and the
     * engine plays a key on top of the bind pose, so the rest is taken out of it. FBX keys come without the bone's
     * pre-rotation.
     */
    class NodeRest(rotation: Quaternionf, val scale: Vector3f) {
        private val inverse = Quaternionf(rotation).conjugate()

        fun relative(key: Quaternionf): Quaternionf = key.premul(inverse)

        companion object {
            val NONE = NodeRest(Quaternionf(), Vector3f(1f))

            fun of(node: AINode): NodeRest {
                val basis = basisOf(node.mTransformation())
                val scale = basis.getScale(Vector3f())
                val flat = minOf(scale.x, scale.y, scale.z) <= 0f
                return if (flat) NONE else NodeRest(basis.getNormalizedRotation(Quaternionf()), scale)
            }
        }
    }

    /**
     * The hips' rest height in their parent and the parent-to-hips turn, from the clip file's own node tree. A clip's
     * hips height is `key - rest`, so a clip that crouches plays crouched on a skeleton whose bind pose stands.
     */
    class HipsRest(private val restY: Float?, private val toLocal: Matrix3f) {
        /** Without a rest node, the first key is the rest: the hips keep their movement, not their height. */
        fun resolve(firstKeyY: Float): HipsRest = if (restY != null) this else HipsRest(firstKeyY, toLocal)

        /** The channel value (bone frame, metres) for a key at [keyY] in the parent's units. */
        fun channel(keyY: Float, metresPerUnit: Float, out: Vector3f): Vector3f =
            toLocal.transform(out.set(0f, (keyY - (restY ?: keyY)) * metresPerUnit, 0f))

        companion object {
            val NONE = HipsRest(null, Matrix3f())

            fun of(scene: AIScene, aiAnim: AIAnimation): HipsRest {
                val channels = aiAnim.mChannels()
                val names = (0 until if (channels == null) 0 else aiAnim.mNumChannels())
                    .map { AINodeAnim.create(requireNotNull(channels).get(it)).mNodeName().dataString() }
                val hips = names.firstOrNull { BoneNameMapper.map(it).equals("Hips", ignoreCase = true) }
                val node = hips?.let { name -> scene.mRootNode()?.let { find(it, name) } }
                val t = node?.mTransformation()
                val basis = t?.let(::basisOf)
                val invertible = t != null && basis != null && basis.determinant() != 0f
                return if (invertible) HipsRest(requireNotNull(t).b4(), requireNotNull(basis).invert()) else NONE
            }

            private fun find(node: AINode, name: String): AINode? {
                val children = node.mChildren()
                if (node.mName().dataString() == name) return node
                return (0 until if (children == null) 0 else node.mNumChildren())
                    .firstNotNullOfOrNull { find(AINode.create(requireNotNull(children).get(it)), name) }
            }
        }
    }
}
