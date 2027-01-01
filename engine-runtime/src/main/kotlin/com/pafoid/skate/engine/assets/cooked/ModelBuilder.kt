package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.loaders.GltfReferences
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.loading.AssetUpload
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.render.VAOLoader
import org.joml.Matrix4f
import java.nio.ByteBuffer

class DecodedModelData(
    override val path: String,
    val data: ModelData,
    internal val textures: MutableMap<String, TextureData>,
    /** Read with the model, so building it needs no file. Null when it was decoded from a pack entry. */
    internal val settings: ModelImportSettings? = null,
) : DecodedModel {
    val textureKeys: Set<String> get() = textures.keys
}

/** Builds a model the same way whether Assimp read it or it came from a cooked `.skmodel`. */
class ModelBuilder(private val textureLoader: TextureLoader, private val vaoLoader: VAOLoader) {

    /** [readImage] gives an external texture's bytes by path (a pack entry); null reads the file. */
    fun decode(data: ModelData, path: String, readImage: ((String) -> ByteArray?)? = null): DecodedModelData {
        val textures = HashMap<String, TextureData>()
        try {
            for (part in data.parts) for (ref in part.material.textures) {
                val key = textureKey(ref, path)
                if (key !in textures) textures[key] = decodeTexture(data, ref, key, readImage, path)
            }
        } catch (e: Throwable) {
            textures.values.forEach(textureLoader::discard)
            throw e
        }
        val settings = if (readImage == null) ModelImportSettings.forPath(path) else null
        return DecodedModelData(path, data, textures, settings)
    }

    /** Must be called on the GL thread. Frees the decoded textures, also on failure. */
    fun build(
        decoded: DecodedModelData,
        path: String = decoded.path,
        settings: ModelImportSettings = decoded.settings ?: ModelImportSettings.forPath(path),
    ): `3dModel` = buildInSteps(decoded, path, settings).finish()

    /** [build] in steps: a texture (or a slice of one) or a mesh part each. */
    fun buildInSteps(
        decoded: DecodedModelData,
        path: String,
        settings: ModelImportSettings = decoded.settings ?: ModelImportSettings.forPath(path),
    ): AssetUpload<`3dModel`> = AssetUpload {
        try {
            val textures = uploadTextures(decoded)
            val parts = decoded.data.parts.map { part -> meshPart(part, decoded.path, textures).also { yield(Unit) } }
            `3dModel`(mesh = parts, skeleton = skeletonOf(decoded.data), path = path)
                .also { it.importSettings = settings }
        } finally {
            discard(decoded)
        }
    }

    /** By [textureKey]. */
    private suspend fun SequenceScope<Unit>.uploadTextures(decoded: DecodedModelData): Map<String, Texture> {
        val loaded = HashMap<String, Texture>()
        for (ref in decoded.data.parts.flatMap { it.material.textures }) {
            val key = textureKey(ref, decoded.path)
            if (key in loaded) continue
            val pixels = decoded.textures.remove(key) ?: decodeTexture(decoded.data, ref, key, null)
            loaded[key] = with(textureLoader) { uploadInSteps(pixels) }
            yield(Unit)
        }
        return loaded
    }

    private fun meshPart(part: PartData, modelPath: String, textures: Map<String, Texture>): MeshPart {
        fun texture(ref: String?): Texture? = ref?.let { textures[textureKey(it, modelPath)] }
        val m = part.material
        val material = Material(
            baseColorTexture = texture(m.baseColorTexture),
            normalMap = texture(m.normalMap),
            metallicRoughnessTexture = texture(m.metallicRoughnessTexture),
            aoTexture = texture(m.aoTexture),
            emissiveTexture = texture(m.emissiveTexture),
            doubleSided = m.doubleSided,
            alphaMode = m.alphaMode,
            alphaCutoff = m.alphaCutoff,
            name = m.name,
        ).also { it.baseColor.set(m.baseColor); it.emissiveFactor.set(m.emissive) }
        return vaoLoader.loadToVAO(
            part.positions, part.texCoords, part.normals, part.indices, part.positions, part.tangents, part.colors,
            part.texCoords1, part.joints, part.weights, material,
        ).also { it.name = part.name }
    }

    /** No GL: the model keeps its path and skeleton, without meshes or textures. */
    fun reference(data: ModelData, path: String, settings: ModelImportSettings = ModelImportSettings.forPath(path)): `3dModel` =
        `3dModel`(path = path, skeleton = skeletonOf(data)).also { it.importSettings = settings }

    fun discard(decoded: DecodedModelData) {
        decoded.textures.values.forEach(textureLoader::discard)
        decoded.textures.clear()
    }

    private fun decodeTexture(data: ModelData, ref: String, key: String, readImage: ((String) -> ByteArray?)?, modelPath: String = ""): TextureData {
        if (ref.startsWith("*")) {
            val bytes = data.embedded[ref.substring(1).toIntOrNull()] ?: throw IllegalStateException("Missing embedded texture $ref in $key")
            return textureLoader.decodeFromMemory(direct(bytes), forUpload = true)
        }
        val bytes = readImage?.let { read -> GltfReferences.resolve(modelPath, ref)?.let(read) ?: read(key) }
            ?: return textureLoader.decodeFromFile(key, forUpload = true)
        return textureLoader.decodeFromMemory(direct(bytes), filePath = key, forUpload = true)
    }

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    companion object {
        /** The skeleton a model built from [data] has; null without one. CPU only, on any thread. */
        fun skeletonOf(data: ModelData): Skeleton? = data.skeleton?.let { Skeleton(bone(it), data.boneCount) }

        private fun bone(data: BoneData): Bone = Bone(data.index, data.name, Matrix4f(data.bindLocal)).also { bone ->
            bone.inverseBindMatrix.set(data.inverseBind)
            data.children.forEach { bone.addChild(bone(it)) }
        }

        /** glTF/OBJ texture URIs are relative to the model file, not the working directory. */
        fun textureKey(ref: String, modelPath: String): String =
            if (ref.startsWith("*")) "Embedded::$modelPath::${ref.substring(1)}" else GltfReferences.texturePath(modelPath, ref)
    }
}
