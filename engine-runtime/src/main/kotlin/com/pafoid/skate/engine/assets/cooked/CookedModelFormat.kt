package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

class CookedModel(val model: ModelData?, val clips: List<Animation>)

/**
 * The `.skmodel` written next to each packed model or animation, read without Assimp on every platform. Big-endian
 * magic and [VERSION], then a deflated body; clip keys are stored as `AnimationLoader` read them, not resampled.
 */
object CookedModelFormat {
    const val EXTENSION = "skmodel"

    /** 2: material colours are sRGB, as Material holds them, and the emissive factor is stored. */
    const val VERSION = 2
    private const val MAGIC = 0x534B4D44 // "SKMD"

    /** `.skanim` clips are already engine data. */
    val SOURCE_EXTENSIONS = setOf("obj", "fbx", "gltf", "glb", "dae")

    fun isCookable(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in SOURCE_EXTENSIONS

    fun cookedPath(path: String): String = "$path.$EXTENSION"

    fun encode(cooked: CookedModel): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply { writeInt(MAGIC); writeInt(VERSION); flush() }
        DataOutputStream(DeflaterOutputStream(out)).use { d ->
            val model = cooked.model
            d.writeBoolean(model != null)
            if (model != null) writeModel(d, model)
            d.writeInt(cooked.clips.size)
            cooked.clips.forEach { writeClip(d, it) }
        }
        return out.toByteArray()
    }

    /**
     * The cooked file in [bytes]; its clips get [path] as theirs. An [IOException] for a foreign, short or newer file,
     * an [OutdatedSchemaException] for an older one (no upgrade on load, GameEngine.md rule 8: pack the game again).
     */
    fun decode(bytes: ByteArray, path: String): CookedModel {
        val header = DataInputStream(ByteArrayInputStream(bytes))
        try {
            if (header.readInt() != MAGIC) throw IOException("not a .$EXTENSION file")
            val version = header.readInt()
            if (version > VERSION) throw IOException(".$EXTENSION version $version is newer than this engine reads ($VERSION)")
            if (version < 1) throw IOException("bad .$EXTENSION version $version")
            if (version < VERSION) throw OutdatedSchemaException(FileKind.COOKED_MODEL, version)
            DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes, 8, bytes.size - 8))).use { d ->
                val model = if (d.readBoolean()) readModel(d) else null
                val clips = List(count(d)) { readClip(d, path) }
                return CookedModel(model, clips)
            }
        } catch (e: EOFException) {
            throw IOException(".$EXTENSION file is cut short", e)
        }
    }

    private fun writeModel(d: DataOutputStream, model: ModelData) {
        d.writeInt(model.parts.size)
        for (p in model.parts) {
            d.writeUTF(p.name)
            floats(d, p.positions); floats(d, p.texCoords); floats(d, p.texCoords1); floats(d, p.normals)
            floats(d, p.tangents); floats(d, p.colors); ints(d, p.joints); floats(d, p.weights); ints(d, p.indices)
            val m = p.material
            d.writeUTF(m.name)
            d.writeFloat(m.baseColor.x); d.writeFloat(m.baseColor.y); d.writeFloat(m.baseColor.z); d.writeFloat(m.baseColor.w)
            d.writeFloat(m.emissive.x); d.writeFloat(m.emissive.y); d.writeFloat(m.emissive.z)
            d.writeBoolean(m.doubleSided)
            d.writeUTF(m.alphaMode.name)
            d.writeFloat(m.alphaCutoff)
            listOf(m.baseColorTexture, m.normalMap, m.metallicRoughnessTexture, m.aoTexture, m.emissiveTexture).forEach { optional(d, it) }
        }
        d.writeInt(model.boneCount)
        d.writeBoolean(model.skeleton != null)
        model.skeleton?.let { writeBone(d, it) }
        d.writeInt(model.embedded.size)
        for ((index, image) in model.embedded.toSortedMap()) {
            d.writeInt(index)
            d.writeInt(image.size)
            d.write(image)
        }
    }

    private fun readModel(d: DataInputStream): ModelData {
        val parts = List(count(d)) {
            val name = d.readUTF()
            val positions = floats(d); val texCoords = floats(d); val texCoords1 = floats(d); val normals = floats(d)
            val tangents = floats(d); val colors = floats(d); val joints = ints(d); val weights = floats(d); val indices = ints(d)
            val material = MaterialData(
                name = d.readUTF(),
                baseColor = Vector4f(d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat()),
                emissive = Vector3f(d.readFloat(), d.readFloat(), d.readFloat()),
                doubleSided = d.readBoolean(),
                alphaMode = enumValue<AlphaMode>(d.readUTF()),
                alphaCutoff = d.readFloat(),
                baseColorTexture = optional(d),
                normalMap = optional(d),
                metallicRoughnessTexture = optional(d),
                aoTexture = optional(d),
                emissiveTexture = optional(d),
            )
            PartData(name, positions, texCoords, texCoords1, normals, tangents, colors, joints, weights, indices, material)
        }
        val boneCount = d.readInt()
        val skeleton = if (d.readBoolean()) readBone(d) else null
        val embedded = HashMap<Int, ByteArray>()
        repeat(count(d)) { embedded[d.readInt()] = ByteArray(count(d)).also(d::readFully) }
        return ModelData(parts, skeleton, boneCount, embedded)
    }

    private fun writeBone(d: DataOutputStream, bone: BoneData) {
        d.writeInt(bone.index)
        d.writeUTF(bone.name)
        matrix(d, bone.bindLocal)
        matrix(d, bone.inverseBind)
        d.writeInt(bone.children.size)
        bone.children.forEach { writeBone(d, it) }
    }

    private fun readBone(d: DataInputStream): BoneData {
        val index = d.readInt()
        val name = d.readUTF()
        val bindLocal = matrix(d)
        val inverseBind = matrix(d)
        return BoneData(index, name, bindLocal, inverseBind, List(count(d)) { readBone(d) })
    }

    private fun writeClip(d: DataOutputStream, clip: Animation) {
        d.writeUTF(clip.name)
        d.writeFloat(clip.duration)
        d.writeInt(clip.channels.size)
        for (c in clip.channels) {
            d.writeUTF(c.targetNodeName)
            d.writeUTF(c.path.name)
            writeSampler(d, c.sampler)
        }
        d.writeBoolean(clip.rootOffsets != null)
        clip.rootOffsets?.let { writeSampler(d, it) }
        d.writeUTF(clip.rootOffsetsBone)
    }

    private fun readClip(d: DataInputStream, path: String): Animation {
        val name = d.readUTF()
        val duration = d.readFloat()
        val channels = List(count(d)) {
            val target = d.readUTF()
            val channelPath = enumValue<AnimationPath>(d.readUTF())
            AnimationChannel(readSampler(d), target, channelPath)
        }
        val rootOffsets = if (d.readBoolean()) readSampler(d) else null
        return Animation(name, channels, duration, path, rootOffsets = rootOffsets, rootOffsetsBone = d.readUTF())
    }

    private fun writeSampler(d: DataOutputStream, s: AnimationSampler) {
        d.writeUTF(s.interpolation.name)
        d.writeInt(s.componentsPerValue)
        floats(d, s.times)
        floats(d, s.values)
    }

    private fun readSampler(d: DataInputStream): AnimationSampler {
        val interpolation = enumValue<InterpolationType>(d.readUTF())
        val components = d.readInt()
        return AnimationSampler(floats(d), floats(d), interpolation, components)
    }

    private fun optional(d: DataOutputStream, value: String?) {
        d.writeBoolean(value != null)
        if (value != null) d.writeUTF(value)
    }

    private fun optional(d: DataInputStream): String? = if (d.readBoolean()) d.readUTF() else null

    private fun matrix(d: DataOutputStream, m: Matrix4f) = FloatArray(16).also(m::get).forEach(d::writeFloat)

    private fun matrix(d: DataInputStream): Matrix4f = Matrix4f().set(FloatArray(16) { d.readFloat() })

    private fun floats(d: DataOutputStream, values: FloatArray) {
        d.writeInt(values.size)
        val bytes = ByteBuffer.allocate(values.size * 4)
        bytes.asFloatBuffer().put(values)
        d.write(bytes.array())
    }

    private fun floats(d: DataInputStream): FloatArray {
        val n = count(d)
        val bytes = ByteArray(n * 4).also(d::readFully)
        return FloatArray(n).also { ByteBuffer.wrap(bytes).asFloatBuffer().get(it) }
    }

    private fun ints(d: DataOutputStream, values: IntArray) {
        d.writeInt(values.size)
        val bytes = ByteBuffer.allocate(values.size * 4)
        bytes.asIntBuffer().put(values)
        d.write(bytes.array())
    }

    private fun ints(d: DataInputStream): IntArray {
        val n = count(d)
        val bytes = ByteArray(n * 4).also(d::readFully)
        return IntArray(n).also { ByteBuffer.wrap(bytes).asIntBuffer().get(it) }
    }

    private fun count(d: DataInputStream): Int = d.readInt().also { if (it < 0 || it > MAX_COUNT) throw IOException("bad .$EXTENSION count $it") }

    private inline fun <reified E : Enum<E>> enumValue(name: String): E =
        runCatching { enumValueOf<E>(name) }.getOrElse { throw IOException("bad .$EXTENSION value $name") }

    private const val MAX_COUNT = 1 shl 28
}
