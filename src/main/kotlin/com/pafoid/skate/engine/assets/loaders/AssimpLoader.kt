package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.loaders.BoneNameMapper
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.BoneInfo
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.assimp.AIBone
import org.lwjgl.assimp.AIMaterial
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.AINode
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.AIString
import org.lwjgl.assimp.AITexture
import org.lwjgl.assimp.AIColor4D
import org.lwjgl.assimp.Assimp.AI_MATKEY_BASE_COLOR
import org.lwjgl.assimp.Assimp.AI_MATKEY_GLTF_ALPHACUTOFF
import org.lwjgl.assimp.Assimp.aiGetMaterialColor
import org.lwjgl.assimp.Assimp.aiTextureType_NONE
import org.lwjgl.assimp.Assimp.AI_MATKEY_GLTF_ALPHAMODE
import org.lwjgl.assimp.Assimp.AI_MATKEY_NAME
import org.lwjgl.assimp.Assimp.AI_MATKEY_TWOSIDED
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiGetMaterialFloatArray
import org.lwjgl.assimp.Assimp.aiGetMaterialIntegerArray
import org.lwjgl.assimp.Assimp.aiGetMaterialString
import org.lwjgl.assimp.Assimp.aiGetMaterialTexture
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiImportFileFromMemory
import org.lwjgl.assimp.Assimp.aiProcess_CalcTangentSpace
import org.lwjgl.assimp.Assimp.aiProcess_FlipUVs
import org.lwjgl.assimp.Assimp.aiProcess_GenSmoothNormals
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_LimitBoneWeights
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import org.lwjgl.assimp.Assimp.aiReturn_SUCCESS
import org.lwjgl.assimp.Assimp.aiTextureType_AMBIENT_OCCLUSION
import org.lwjgl.assimp.Assimp.aiTextureType_BASE_COLOR
import org.lwjgl.assimp.Assimp.aiTextureType_DIFFUSE
import org.lwjgl.assimp.Assimp.aiTextureType_EMISSIVE
import org.lwjgl.assimp.Assimp.aiTextureType_LIGHTMAP
import org.lwjgl.assimp.Assimp.aiTextureType_METALNESS
import org.lwjgl.assimp.Assimp.aiTextureType_NORMALS
import org.lwjgl.assimp.Assimp.aiTextureType_UNKNOWN
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer
import java.nio.IntBuffer

/**
 * A model decoded on a worker (AST-47): the imported scene plus every material texture already decoded by STB, so
 * [AssimpLoader.buildModel] on the main thread only creates VAOs and GPU textures. Hand it to `buildModel` or
 * [AssimpLoader.releaseDecoded], exactly once.
 */
interface DecodedModel {
    val path: String
}

class AssimpDecodedModel internal constructor(
    override val path: String,
    internal val scene: AIScene,
    internal val textures: MutableMap<String, TextureData>,
) : DecodedModel {
    /** Keys of the material textures decoded with the scene (`Embedded::<model>::<index>` or a file path). */
    val textureKeys: Set<String> get() = textures.keys
}

class AssimpLoader(
    private val textureLoader: TextureLoader,
    private val vaoLoader: VAOLoader,
) {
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
        /** Every texture type [processMesh] reads, so [decodeModel] decodes the same set. */
        private val MATERIAL_TEXTURE_TYPES = intArrayOf(
            aiTextureType_DIFFUSE, aiTextureType_BASE_COLOR, aiTextureType_NORMALS, aiTextureType_METALNESS,
            aiTextureType_UNKNOWN, aiTextureType_AMBIENT_OCCLUSION, aiTextureType_LIGHTMAP, aiTextureType_EMISSIVE,
        )

        fun formatHint(path: String): String =
            path.substringAfterLast('/').substringAfterLast('\\').substringAfterLast('.', "").lowercase()

        /** Whether [path] is glTF (`.gltf`, `.glb`), whose materials' colour factors are applied (AST-67). */
        fun isGltf(path: String): Boolean = formatHint(path) in setOf("gltf", "glb")

        /** Imports a model or animation file held in memory, using [path] only for its format hint; null on failure. */
        fun importFromMemory(buffer: ByteBuffer, path: String, flags: Int = IMPORT_FLAGS): AIScene? =
            aiImportFileFromMemory(buffer, flags, formatHint(path))
    }

    fun loadModel(buffer: ByteBuffer, filePath: String): `3dModel` {
        try {
            val scene = importFromMemory(buffer, filePath)
                ?: throw RuntimeException("Error loading model $filePath: " + aiGetErrorString())
            return loadModel(scene, filePath)
        } finally {
            MemoryUtil.memFree(buffer)
        }
    }

    fun loadModel(modelData: ByteArray, filePath: String): `3dModel` {
        val buffer = MemoryUtil.memAlloc(modelData.size)
        try {
            buffer.put(modelData)
            buffer.flip()
            val scene = importFromMemory(buffer, filePath)
                ?: throw RuntimeException("Error loading model $filePath: " + aiGetErrorString())
            return loadModel(scene, filePath)
        } finally {
            MemoryUtil.memFree(buffer)
        }
    }

    /** Thread-safe, CPU only: the heavy file import. Pass the result to [buildModel] on the GL thread. */
    fun importScene(filePath: String): AIScene =
        aiImportFile(filePath, IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading model: " + aiGetErrorString())

    /**
     * Thread-safe, CPU only (AST-47): imports [filePath] and STB-decodes every material texture it uses (embedded or
     * next to the model). Pass the result to [buildModel] on the GL thread, or to [releaseDecoded].
     */
    fun decodeModel(filePath: String): AssimpDecodedModel {
        val scene = importScene(filePath)
        val textures = HashMap<String, TextureData>()
        try {
            val materials = scene.mMaterials()
            if (materials != null) for (m in 0 until scene.mNumMaterials()) {
                val material = AIMaterial.create(materials.get(m))
                for (type in MATERIAL_TEXTURE_TYPES) {
                    val ref = materialTextureRef(material, type) ?: continue
                    val key = textureKey(ref, filePath)
                    if (key !in textures) textures[key] = decodeMaterialTexture(scene, ref, key)
                }
            }
        } catch (e: Throwable) {
            textures.values.forEach(textureLoader::discard)
            aiReleaseImport(scene)
            throw e
        }
        return AssimpDecodedModel(filePath, scene, textures)
    }

    /** Must be called on the GL thread: uploads the [decodeModel] result. Releases it, also on failure. */
    fun buildModel(decoded: AssimpDecodedModel, filePath: String = decoded.path): `3dModel` = try {
        loadModel(decoded.scene, filePath, decoded.textures)
    } finally {
        decoded.textures.values.forEach(textureLoader::discard)
        decoded.textures.clear()
    }

    /** Frees a [decodeModel] result that will not be built. */
    fun releaseDecoded(decoded: AssimpDecodedModel) {
        decoded.textures.values.forEach(textureLoader::discard)
        decoded.textures.clear()
        aiReleaseImport(decoded.scene)
    }

    /** Must be called on the GL thread (creates VAOs and textures). Releases the imported scene once. */
    fun buildModel(scene: AIScene, filePath: String): `3dModel` = loadModel(scene, filePath)

    fun releaseScene(scene: AIScene) = org.lwjgl.assimp.Assimp.aiReleaseImport(scene)

    fun loadModel(filePath: String): `3dModel` {
        val scene = aiImportFile(filePath, IMPORT_FLAGS)
            ?: throw RuntimeException("Error loading model: " + aiGetErrorString())
        return loadModel(scene, filePath)
    }

    /** Builds the model on the GL thread and releases [scene] (also on failure). */
    fun loadModel(scene: AIScene, filePath: String = "*packed"): `3dModel` = loadModel(scene, filePath, HashMap())

    private fun loadModel(scene: AIScene, filePath: String, predecoded: MutableMap<String, TextureData>): `3dModel` = try {
        buildFromScene(scene, filePath, MaterialTextures(predecoded))
    } finally {
        aiReleaseImport(scene)
    }

    private fun buildFromScene(scene: AIScene, filePath: String, embeddedTextures: MaterialTextures): `3dModel` {
        val meshParts = mutableListOf<MeshPart>()

        // Collect Bone Information
        val boneNames = mutableListOf<String>()
        val boneInfoMap = mutableMapOf<String, BoneInfo>()

        for (i in 0 until scene.mNumMeshes()) {
            val meshes = scene.mMeshes() ?: continue
            val mesh = AIMesh.create(meshes.get(i))
            for (b in 0 until mesh.mNumBones()) {
                val bones = mesh.mBones() ?: continue
                val bone = AIBone.create(bones.get(b))
                val name = BoneNameMapper.map(bone.mName().dataString())
                if (!boneNames.contains(name)) {
                    boneNames.add(name)
                    val offsetMatrix = bone.mOffsetMatrix().toJomlMatrix()
                    boneInfoMap[name] = BoneInfo(boneNames.size - 1, offsetMatrix)
                }
            }
        }

        val importSettings = ModelImportSettings.forPath(filePath)
        val rootTransform = importSettings.rootTransform()
        val rootNode = scene.mRootNode() ?: throw RuntimeException("Error loading model: " + aiGetErrorString())
        processNode(rootNode, scene, rootTransform, meshParts, embeddedTextures, filePath, boneInfoMap)

        // Build Skeleton Hierarchy
        val rootBone = buildHierarchy(rootNode, boneInfoMap, rootTransform)

        // Recalculate Inverse Bind Matrices (IBMs) to match our modified hierarchy (Scale/Rotation)
        // This ensures the skinning equation (BoneWorld * IBM) is Identity at Bind Pose.
        if (rootBone != null) {
            rootBone.calculateWorldTransforms(Matrix4f())

            // Helper to find bone by name (since Skeleton class isn't built yet)
            fun findBone(node: Bone, name: String): Bone? {
                if (node.name == name) return node
                for (child in node.children) {
                    val res = findBone(child, name)
                    if (res != null) return res
                }
                return null
            }

            boneInfoMap.forEach { (name, info) ->
                val bone = findBone(rootBone, name)
                if (bone != null) {
                    // IBM = Inverse(BindPoseWorld)
                    bone.worldTransform.invert(info.offsetMatrix)
                    // Also update the bone's own storage
                    bone.inverseBindMatrix.set(info.offsetMatrix)
                }
            }
        }

        val skeleton = if (rootBone != null) Skeleton(rootBone, boneNames.size) else null

        return `3dModel`(mesh = meshParts, skeleton = skeleton, path = filePath).also { it.importSettings = importSettings }
    }

    /** [import] is the AST-46 import transform, applied above the scene root so the skeleton matches the meshes. */
    private fun buildHierarchy(aiNode: AINode, boneInfoMap: Map<String, BoneInfo>, import: Matrix4f? = null): Bone? {
        val name = BoneNameMapper.map(aiNode.mName().dataString())
        val boneInfo = boneInfoMap[name]

        val localTransform = aiNode.mTransformation().toJomlMatrix()
        if (import != null) import.mul(localTransform, localTransform)

        val bone = Bone(boneInfo?.index ?: -1, name, localTransform)
        boneInfo?.let { bone.inverseBindMatrix.set(it.offsetMatrix) }

        for (i in 0 until aiNode.mNumChildren()) {
            val children = aiNode.mChildren() ?: continue
            val childAiNode = AINode.create(children.get(i))
            val childBone = buildHierarchy(childAiNode, boneInfoMap)
            if (childBone != null) {
                bone.addChild(childBone)
            }
        }

        if (bone.index != -1 || bone.children.isNotEmpty()) {
            return bone
        }
        return null
    }

    private fun processNode(
        node: AINode,
        scene: AIScene,
        parentTransform: Matrix4f,
        meshParts: MutableList<MeshPart>,
        embeddedTextures: MaterialTextures,
        filePath: String,
        boneInfoMap: Map<String, BoneInfo>,
    ) {
        val nodeTransform = parentTransform.mul(node.mTransformation().toJomlMatrix(), Matrix4f())

        for (i in 0 until node.mNumMeshes()) {
            val nodeMeshes = node.mMeshes() ?: continue
            val meshIndex = nodeMeshes.get(i)
            val sceneMesh = scene.mMeshes() ?: continue
            val mesh = AIMesh.create(sceneMesh.get(meshIndex))
            meshParts.add(processMesh(mesh, scene, nodeTransform, embeddedTextures, filePath, boneInfoMap))
        }

        for (i in 0 until node.mNumChildren()) {
            val children = node.mChildren() ?: continue
            val child = AINode.create(children.get(i))
            processNode(child, scene, nodeTransform, meshParts, embeddedTextures, filePath, boneInfoMap)
        }
    }

    private fun processMesh(
        mesh: AIMesh,
        scene: AIScene,
        transform: Matrix4f,
        embeddedTextures: MaterialTextures,
        filePath: String,
        boneInfoMap: Map<String, BoneInfo>
    ): MeshPart {
        val materialData = Material()
        
        val materialIndex = mesh.mMaterialIndex()
        if (materialIndex >= 0) {
            val materials = scene.mMaterials() ?: throw RuntimeException("Error loading model: " + aiGetErrorString())
            val material = AIMaterial.create(materials.get(materialIndex))

            materialData.baseColorTexture =
                loadMaterialTexture(scene, material, aiTextureType_DIFFUSE, filePath, embeddedTextures) ?:
                                           loadMaterialTexture(scene, material, aiTextureType_BASE_COLOR, filePath, embeddedTextures)

            materialData.normalMap =
                loadMaterialTexture(scene, material, aiTextureType_NORMALS, filePath, embeddedTextures)

            materialData.metallicRoughnessTexture =
                loadMaterialTexture(scene, material, aiTextureType_METALNESS, filePath, embeddedTextures) ?:
                                                   loadMaterialTexture(scene, material, aiTextureType_UNKNOWN, filePath, embeddedTextures)

            materialData.aoTexture =
                loadMaterialTexture(scene, material, aiTextureType_AMBIENT_OCCLUSION, filePath, embeddedTextures) ?:
                                    loadMaterialTexture(scene, material, aiTextureType_LIGHTMAP, filePath, embeddedTextures)

            materialData.emissiveTexture =
                loadMaterialTexture(scene, material, aiTextureType_EMISSIVE, filePath, embeddedTextures)

            // AST-67: glTF's baseColorFactor multiplies the texture. Only glTF: OBJ and FBX diffuse colours stay ignored,
            // as the models in use were made with them unused.
            if (isGltf(filePath)) {
                AIColor4D.calloc().use { color ->
                    if (aiGetMaterialColor(material, AI_MATKEY_BASE_COLOR, aiTextureType_NONE, 0, color) == aiReturn_SUCCESS) {
                        materialData.baseColor.set(color.r(), color.g(), color.b(), color.a())
                    }
                }
            }

            AIString.calloc().use { name ->
                if (aiGetMaterialString(material, AI_MATKEY_NAME, 0, 0, name) == aiReturn_SUCCESS) materialData.name = name.dataString()
            }

            val doubleSided = IntArray(1)
            if (aiGetMaterialIntegerArray(material, AI_MATKEY_TWOSIDED, 0, 0, doubleSided, intArrayOf(1)) == aiReturn_SUCCESS) {
                materialData.doubleSided = doubleSided[0] != 0
            }

            val alphaModeString = AIString.calloc()
            if (aiGetMaterialString(material, AI_MATKEY_GLTF_ALPHAMODE, 0, 0, alphaModeString) == aiReturn_SUCCESS) {
                try {
                    materialData.alphaMode = AlphaMode.valueOf(alphaModeString.dataString())
                } catch (e: Exception) {
                    materialData.alphaMode = AlphaMode.OPAQUE
                }
            }
            alphaModeString.free()

            val alphaCutoffArray = FloatArray(1)
            if (aiGetMaterialFloatArray(material, AI_MATKEY_GLTF_ALPHACUTOFF, 0, 0, alphaCutoffArray, intArrayOf(1)) == aiReturn_SUCCESS) {
                materialData.alphaCutoff = alphaCutoffArray[0]
            }
        }

        val numVertices = mesh.mNumVertices()
        val vertices = FloatArray(numVertices * 3)
        val normals = FloatArray(numVertices * 3)
        val texCoords = FloatArray(numVertices * 2)
        val texCoords1 = FloatArray(numVertices * 2)
        val tangents = FloatArray(numVertices * 3)
        val colors = FloatArray(numVertices * 4)
        val joints = IntArray(numVertices * 4)
        val weights = FloatArray(numVertices * 4)
        
        for (v in 0 until numVertices) {
            val vertex = mesh.mVertices().get(v)
            val vVec = Vector3f(vertex.x(), vertex.y(), vertex.z())
            transform.transformPosition(vVec)
            vertices[v * 3] = vVec.x
            vertices[v * 3 + 1] = vVec.y
            vertices[v * 3 + 2] = vVec.z

            val norms = mesh.mNormals()
            if (norms != null) {
                val normal = norms.get(v)
                val nVec = Vector3f(normal.x(), normal.y(), normal.z())
                transform.transformDirection(nVec)
                if (nVec.lengthSquared() > 0f) nVec.normalize()
                normals[v * 3] = nVec.x
                normals[v * 3 + 1] = nVec.y
                normals[v * 3 + 2] = nVec.z
            }

            val meshTangents = mesh.mTangents()

            if (meshTangents != null) {
                val tangent = meshTangents.get(v)
                val tVec = Vector3f(tangent.x(), tangent.y(), tangent.z())
                transform.transformDirection(tVec)
                if (tVec.lengthSquared() > 0f) tVec.normalize()
                tangents[v * 3] = tVec.x
                tangents[v * 3 + 1] = tVec.y
                tangents[v * 3 + 2] = tVec.z
            }

            val meshColors = mesh.mColors(0)
            if (meshColors != null) {
                val color = meshColors.get(v)
                colors[v * 4] = color.r()
                colors[v * 4 + 1] = color.g()
                colors[v * 4 + 2] = color.b()
                colors[v * 4 + 3] = color.a()
            } else {
                colors[v * 4] = 1f; colors[v * 4 + 1] = 1f; colors[v * 4 + 2] = 1f; colors[v * 4 + 3] = 1f
            }

            var meshTexCoords = mesh.mTextureCoords(0)
            if (meshTexCoords != null) {
                val texCoord = meshTexCoords.get(v)
                texCoords[v * 2] = texCoord.x()
                texCoords[v * 2 + 1] = texCoord.y()
            }

            meshTexCoords = mesh.mTextureCoords(1)
            if (meshTexCoords != null) {
                val texCoord = meshTexCoords.get(v)
                texCoords1[v * 2] = texCoord.x()
                texCoords1[v * 2 + 1] = texCoord.y()
            }
        }

        // Process Bones for Joints/Weights
        val inverseBindMatrices = mutableListOf<Matrix4f>()
        for (b in 0 until mesh.mNumBones()) {
            val bones = mesh.mBones() ?: continue
            val bone = AIBone.create(bones.get(b))
            val name = BoneNameMapper.map(bone.mName().dataString())
            val boneIndex = boneInfoMap[name]?.index ?: b
            
            val ibm = Matrix4f(boneInfoMap[name]?.offsetMatrix ?: Matrix4f()) 
            inverseBindMatrices.add(ibm)
            
            for (w in 0 until bone.mNumWeights()) {
                val weight = bone.mWeights().get(w)
                val vertexId = weight.mVertexId()
                val weightValue = weight.mWeight()
                
                // Find empty slot in joints/weights for this vertex
                for (slot in 0 until 4) {
                    if (weights[vertexId * 4 + slot] == 0f) {
                        joints[vertexId * 4 + slot] = boneIndex
                        weights[vertexId * 4 + slot] = weightValue
                        break
                    }
                }
            }
        }

        val indices = IntArray(mesh.mNumFaces() * 3)
        var indexPtr = 0
        for (f in 0 until mesh.mNumFaces()) {
            val face = mesh.mFaces().get(f)
            for (ind in 0 until face.mNumIndices()) {
                indices[indexPtr++] = face.mIndices().get(ind)
            }
        }

        // AST-24: all-zero normals in the file survive GenSmoothNormals (it only fills meshes without any).
        val meshNormals = if (MeshNormals.needsRegeneration(normals)) MeshNormals.smooth(vertices, indices) else normals

        return vaoLoader.loadToVAO(
            vertices,
            texCoords,
            meshNormals,
            indices,
            vertices,
            tangents,
            colors,
            texCoords1,
            joints,
            weights,
            materialData
        ).also { it.name = mesh.mName().dataString() }
    }

    private fun loadMaterialTexture(
        scene: AIScene,
        material: AIMaterial,
        type: Int,
        modelPath: String,
        embeddedTextures: MaterialTextures
    ): Texture? {
        val ref = materialTextureRef(material, type) ?: return null
        val key = textureKey(ref, modelPath)
        return embeddedTextures.loaded.getOrPut(key) {
            // Decoded on a worker by decodeModel (AST-47): only the upload is left; otherwise decode here.
            val data = embeddedTextures.predecoded.remove(key) ?: decodeMaterialTexture(scene, ref, key)
            textureLoader.upload(data)
        }
    }

    /** The texture reference of [type] in [material] (`*N` for an embedded one), or null. */
    private fun materialTextureRef(material: AIMaterial, type: Int): String? {
        val path = AIString.calloc()
        try {
            val result = aiGetMaterialTexture(material, type, 0, path, null as IntBuffer?, null, null, null, null, null)
            if (result != aiReturn_SUCCESS) return null
            return path.dataString().ifEmpty { null }
        } finally {
            path.free()
        }
    }

    // glTF/OBJ texture URIs are relative to the model file, not the working directory (AST-22)
    private fun textureKey(ref: String, modelPath: String): String =
        if (ref.startsWith("*")) "Embedded::$modelPath::${ref.substring(1)}" else GltfReferences.texturePath(modelPath, ref)

    /** Thread-safe STB decode of a material texture; [key] is the file path for a non-embedded one. */
    private fun decodeMaterialTexture(scene: AIScene, ref: String, key: String): TextureData {
        if (!ref.startsWith("*")) return textureLoader.decodeFromFile(key)
        val index = ref.substring(1).toInt()
        val texs = scene.mTextures() ?: throw IllegalStateException("Missing embedded texture $ref in $key")
        val tex = AITexture.create(texs.get(index))
        val originalBuffer = MemoryUtil.memByteBuffer(tex.pcData().address(), tex.mWidth())
        val copy = ByteBuffer.allocateDirect(originalBuffer.remaining())
        copy.put(originalBuffer)
        copy.flip()
        return textureLoader.decodeFromMemory(copy)
    }

    /** Textures uploaded while one model builds, and the ones [decodeModel] decoded for it. */
    private class MaterialTextures(val predecoded: MutableMap<String, TextureData>) {
        val loaded = HashMap<String, Texture>()
    }
}
