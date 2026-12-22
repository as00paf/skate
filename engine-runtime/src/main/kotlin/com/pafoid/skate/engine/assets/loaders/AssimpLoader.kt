package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.DecodedModelData
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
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

/** Builds source models the same way as a cooked `.skmodel` in an exported game, through [ModelBuilder]. */
class AssimpLoader(
    private val textureLoader: TextureLoader,
    private val vaoLoader: VAOLoader,
) {
    private val builder = ModelBuilder(textureLoader, vaoLoader)

    companion object {
        /** GenSmoothNormals on every path: without it an OBJ without normals renders with a NaN normal and gets no tangents. */
        const val IMPORT_FLAGS = aiProcess_GenSmoothNormals or aiProcess_Triangulate or aiProcess_FlipUVs or
            aiProcess_JoinIdenticalVertices or aiProcess_CalcTangentSpace or aiProcess_LimitBoneWeights

        /**
         * With an empty hint Assimp only sniffs the first bytes, so an OBJ starting with 200+ bytes of comments fails with
         * "No suitable reader found".
         */
        fun formatHint(path: String): String =
            path.substringAfterLast('/').substringAfterLast('\\').substringAfterLast('.', "").lowercase()

        fun isGltf(path: String): Boolean = formatHint(path) in setOf("gltf", "glb")

        fun importFromMemory(buffer: ByteBuffer, path: String, flags: Int = IMPORT_FLAGS): AIScene? =
            aiImportFileFromMemory(buffer, flags, formatHint(path))

        /** Thread-safe, CPU only; the scene is released. */
        fun readFile(filePath: String): ModelData = read(importFile(filePath), filePath)

        /** CPU only; [buffer] stays the caller's to free. */
        fun readMemory(buffer: ByteBuffer, path: String): ModelData =
            read(importFromMemory(buffer, path) ?: throw RuntimeException("Error loading model $path: " + aiGetErrorString()), path)

        /**
         * The model (null when the import or read fails) and every clip of [filePath] from one import: clips read only
         * animation channels and scene metadata, which the model's post-processing flags leave alone. A file the model
         * import rejects falls back to the clip-only import.
         */
        fun readModelAndClips(filePath: String): Pair<ModelData?, List<Animation>> {
            val scene = runCatching { importFile(filePath) }.getOrNull()
                ?: return null to runCatching { AnimationLoader().loadAnimations(filePath) }.getOrDefault(emptyList())
            return try {
                val model = runCatching { AssimpModelReader.read(scene, filePath) }.getOrNull()
                val clips = if (scene.mNumAnimations() == 0) {
                    emptyList()
                } else {
                    runCatching { AnimationLoader().fromScene(scene, filePath) }.getOrDefault(emptyList())
                }
                model to clips
            } finally {
                aiReleaseImport(scene)
            }
        }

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

    /** Thread-safe, CPU only. Pass the result to [buildModel] on the GL thread. */
    fun decodeModel(filePath: String): AssimpDecodedModel = builder.decode(readFile(filePath), filePath)

    /** GL thread. Releases [decoded], also on failure. */
    fun buildModel(decoded: AssimpDecodedModel, filePath: String = decoded.path): `3dModel` = builder.build(decoded, filePath)

    fun loadModel(filePath: String): `3dModel` = builder.build(builder.decode(readFile(filePath), filePath))

    /** GL thread. Releases [scene], also on failure. */
    fun loadModel(scene: AIScene, filePath: String = "*packed"): `3dModel` = builder.build(builder.decode(read(scene, filePath), filePath))
}
