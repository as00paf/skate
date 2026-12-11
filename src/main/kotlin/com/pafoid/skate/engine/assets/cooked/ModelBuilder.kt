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
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.render.VAOLoader
import org.joml.Matrix4f
import java.nio.ByteBuffer

/** [data] for the model at [path], with its material textures decoded by key ([ModelBuilder.textureKey]). */
class DecodedModelData(
    override val path: String,
    val data: ModelData,
    internal val textures: MutableMap<String, TextureData>,
) : DecodedModel {
    /** Keys of the material textures decoded with the model (`Embedded::<model>::<index>` or a file path). */
    val textureKeys: Set<String> get() = textures.keys
}

/**
 * Turns [ModelData] into a `3dModel` (AST-72), whether Assimp read it or it came from a cooked `.skmodel`: [decode]
 * decodes the material textures (thread-safe), [build] uploads meshes and textures (main thread).
 */
class ModelBuilder(private val textureLoader: TextureLoader, private val vaoLoader: VAOLoader) {

    /**
     * Decodes every material texture of [data] for the model at [path]. [readImage] gives an external texture's bytes
     * by its path next to the model (a pack entry); null: read the file.
     */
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
        return DecodedModelData(path, data, textures)
    }

    /** Must be called on the GL thread. Frees the decoded textures, also on failure. [settings] are informational: the data has them applied. */
    fun build(
        decoded: DecodedModelData,
        path: String = decoded.path,
        settings: ModelImportSettings = ModelImportSettings.forPath(path),
    ): `3dModel` = try {
        val loaded = HashMap<String, Texture>()
        fun texture(ref: String?): Texture? = ref?.let { r ->
            // Keyed as [decode] keyed them: by the file decoded, which [path] (the name the model is cached under) may not be.
            val key = textureKey(r, decoded.path)
            loaded.getOrPut(key) {
                val pixels = decoded.textures.remove(key) ?: decodeTexture(decoded.data, r, key, null)
                textureLoader.upload(pixels)
            }
        }
        val parts = decoded.data.parts.map { part ->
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
            ).also { it.baseColor.set(m.baseColor) }
            vaoLoader.loadToVAO(
                part.positions, part.texCoords, part.normals, part.indices, part.positions, part.tangents, part.colors,
                part.texCoords1, part.joints, part.weights, material,
            ).also { it.name = part.name }
        }
        val skeleton = decoded.data.skeleton?.let { Skeleton(bone(it), decoded.data.boneCount) }
        `3dModel`(mesh = parts, skeleton = skeleton, path = path).also { it.importSettings = settings }
    } finally {
        discard(decoded)
    }

    /** Frees the decoded textures of a model that will not be built. */
    fun discard(decoded: DecodedModelData) {
        decoded.textures.values.forEach(textureLoader::discard)
        decoded.textures.clear()
    }

    private fun bone(data: BoneData): Bone = Bone(data.index, data.name, Matrix4f(data.bindLocal)).also { bone ->
        bone.inverseBindMatrix.set(data.inverseBind)
        data.children.forEach { bone.addChild(bone(it)) }
    }

    private fun decodeTexture(data: ModelData, ref: String, key: String, readImage: ((String) -> ByteArray?)?, modelPath: String = ""): TextureData {
        if (ref.startsWith("*")) {
            val bytes = data.embedded[ref.substring(1).toIntOrNull()] ?: throw IllegalStateException("Missing embedded texture $ref in $key")
            return textureLoader.decodeFromMemory(direct(bytes))
        }
        val bytes = readImage?.let { read -> GltfReferences.resolve(modelPath, ref)?.let(read) ?: read(key) }
            ?: return textureLoader.decodeFromFile(key)
        return textureLoader.decodeFromMemory(direct(bytes), filePath = key)
    }

    private fun direct(bytes: ByteArray): ByteBuffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).flip()

    companion object {
        /** glTF/OBJ texture URIs are relative to the model file, not the working directory (AST-22). */
        fun textureKey(ref: String, modelPath: String): String =
            if (ref.startsWith("*")) "Embedded::$modelPath::${ref.substring(1)}" else GltfReferences.texturePath(modelPath, ref)
    }
}
