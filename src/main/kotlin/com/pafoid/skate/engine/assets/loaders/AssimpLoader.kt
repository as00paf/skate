package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.DecodedModelData
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.VAOLoader
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiImportFileFromMemory
import org.lwjgl.assimp.Assimp.aiProcess_CalcTangentSpace
import org.lwjgl.assimp.Assimp.aiProcess_FlipUVs
import org.lwjgl.assimp.Assimp.aiProcess_GenSmoothNormals
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_LimitBoneWeights
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import java.nio.ByteBuffer

typealias AssimpDecodedModel = DecodedModelData

/**
 * Loads source model files (OBJ, FBX, glTF, DAE) with Assimp: [AssimpModelReader] reads the scene into [ModelData] and
 * [ModelBuilder] builds it, as it builds a cooked `.skmodel` in an exported game (AST-72).
 */
class AssimpLoader(
    private val textureLoader: TextureLoader,
    private val vaoLoader: VAOLoader,
) {
    private val builder = ModelBuilder(textureLoader, vaoLoader)

    companion object {
        /**
         * Every import path uses these. AST-24: GenSmoothNormals was missing from the file paths, so an OBJ without
         * normals loaded with none (lit with a NaN normal) and got no tangents.
         */
        const val IMPORT_FLAGS = aiProcess_GenSmoothNormals or aiProcess_Triangulate or aiProcess_FlipUVs or
            aiProcess_JoinIdenticalVertices or aiProcess_CalcTangentSpace or aiProcess_LimitBoneWeights

        /**
         * The format hint Assimp needs for an in-memory import: [path]'s extension, lowercased (`engine:Models/rail.obj`
         * → `obj`). AST-39: with an empty hint Assimp only sniffs the first bytes, so an OBJ that starts with 200+ bytes
         * of comments (the engine's `rail.obj`) failed with "No suitable reader found … $$$___magic___$$$." and an
         * exported game crashed at start-up.
         */
        fun formatHint(path: String): String =
            path.substringAfterLast('/').substringAfterLast('\\').substringAfterLast('.', "").lowercase()

        /** Whether [path] is glTF (`.gltf`, `.glb`), whose materials' colour factors are applied (AST-67). */
        fun isGltf(path: String): Boolean = formatHint(path) in setOf("gltf", "glb")

        /** Imports a model or animation file held in memory, using [path] only for its format hint; null on failure. */
        fun importFromMemory(buffer: ByteBuffer, path: String, flags: Int = IMPORT_FLAGS): AIScene? =
            aiImportFileFromMemory(buffer, flags, formatHint(path))

        /** [filePath] imported and read into [ModelData]; the scene is released. Thread-safe, CPU only. */
        fun readFile(filePath: String): ModelData = read(importFile(filePath), filePath)

        private fun importFile(filePath: String): AIScene =
            aiImportFile(filePath, IMPORT_FLAGS) ?: throw RuntimeException("Error loading model: " + aiGetErrorString())

        private fun read(scene: AIScene, filePath: String): ModelData = try {
            AssimpModelReader.read(scene, filePath)
        } finally {
            aiReleaseImport(scene)
        }
    }

    fun loadModel(buffer: ByteBuffer, filePath: String): `3dModel` {
        try {
            val scene = importFromMemory(buffer, filePath)
                ?: throw RuntimeException("Error loading model $filePath: " + aiGetErrorString())
            return loadModel(scene, filePath)
        } finally {
            NativeMemory.free(buffer)
        }
    }

    fun loadModel(modelData: ByteArray, filePath: String): `3dModel` {
        val buffer = NativeMemory.alloc(modelData.size)
        buffer.put(modelData).flip()
        return loadModel(buffer, filePath)
    }

    /** Thread-safe, CPU only: the heavy file import. Pass the result to [buildModel] on the GL thread. */
    fun importScene(filePath: String): AIScene = importFile(filePath)

    /**
     * Thread-safe, CPU only (AST-47): imports [filePath] and decodes every material texture it uses (embedded or next
     * to the model). Pass the result to [buildModel] on the GL thread, or to [releaseDecoded].
     */
    fun decodeModel(filePath: String): AssimpDecodedModel = builder.decode(readFile(filePath), filePath)

    /** Must be called on the GL thread: uploads the [decodeModel] result. Releases it, also on failure. */
    fun buildModel(decoded: AssimpDecodedModel, filePath: String = decoded.path): `3dModel` = builder.build(decoded, filePath)

    /** Frees a [decodeModel] result that will not be built. */
    fun releaseDecoded(decoded: AssimpDecodedModel) = builder.discard(decoded)

    /** Must be called on the GL thread (creates VAOs and textures). Releases the imported scene once. */
    fun buildModel(scene: AIScene, filePath: String): `3dModel` = loadModel(scene, filePath)

    fun releaseScene(scene: AIScene) = aiReleaseImport(scene)

    fun loadModel(filePath: String): `3dModel` = builder.build(builder.decode(readFile(filePath), filePath))

    /** Builds the model on the GL thread and releases [scene] (also on failure). */
    fun loadModel(scene: AIScene, filePath: String = "*packed"): `3dModel` = builder.build(builder.decode(read(scene, filePath), filePath))
}
