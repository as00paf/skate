package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.cooked.BoneData
import com.pafoid.skate.engine.assets.cooked.MaterialData
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.cooked.PartData
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.BoneInfo
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.render.material.Srgb
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.lwjgl.assimp.AIBone
import org.lwjgl.assimp.AIColor4D
import org.lwjgl.assimp.AIMaterial
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.AINode
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.AIString
import org.lwjgl.assimp.AITexture
import org.lwjgl.assimp.Assimp.AI_MATKEY_BASE_COLOR
import org.lwjgl.assimp.Assimp.AI_MATKEY_COLOR_EMISSIVE
import org.lwjgl.assimp.Assimp.AI_MATKEY_GLTF_ALPHACUTOFF
import org.lwjgl.assimp.Assimp.AI_MATKEY_GLTF_ALPHAMODE
import org.lwjgl.assimp.Assimp.AI_MATKEY_NAME
import org.lwjgl.assimp.Assimp.AI_MATKEY_TWOSIDED
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiGetMaterialColor
import org.lwjgl.assimp.Assimp.aiGetMaterialFloatArray
import org.lwjgl.assimp.Assimp.aiGetMaterialIntegerArray
import org.lwjgl.assimp.Assimp.aiGetMaterialString
import org.lwjgl.assimp.Assimp.aiGetMaterialTexture
import org.lwjgl.assimp.Assimp.aiReturn_SUCCESS
import org.lwjgl.assimp.Assimp.aiTextureType_AMBIENT_OCCLUSION
import org.lwjgl.assimp.Assimp.aiTextureType_BASE_COLOR
import org.lwjgl.assimp.Assimp.aiTextureType_DIFFUSE
import org.lwjgl.assimp.Assimp.aiTextureType_EMISSIVE
import org.lwjgl.assimp.Assimp.aiTextureType_LIGHTMAP
import org.lwjgl.assimp.Assimp.aiTextureType_METALNESS
import org.lwjgl.assimp.Assimp.aiTextureType_NONE
import org.lwjgl.assimp.Assimp.aiTextureType_NORMALS
import org.lwjgl.assimp.Assimp.aiTextureType_UNKNOWN
import java.nio.IntBuffer

/** Applies the import transform to every vertex and the skeleton root and recomputes inverse bind matrices. CPU only; the caller releases the scene. */
object AssimpModelReader {

    fun read(scene: AIScene, filePath: String): ModelData {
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
                    boneInfoMap[name] = BoneInfo(boneNames.size - 1, bone.mOffsetMatrix().toJomlMatrix())
                }
            }
        }

        val rootTransform = ModelImportSettings.forPath(filePath).rootTransform()
        val rootNode = scene.mRootNode() ?: throw RuntimeException("Error loading model: " + aiGetErrorString())
        val parts = mutableListOf<PartData>()
        val embedded = HashMap<Int, ByteArray>()
        processNode(rootNode, scene, rootTransform, parts, filePath, boneInfoMap, embedded)

        val rootBone = buildHierarchy(rootNode, boneInfoMap, rootTransform)
        // Inverse bind matrices from the modified hierarchy (scale/rotation), so BoneWorld * IBM is identity at bind pose.
        if (rootBone != null) {
            rootBone.calculateWorldTransforms(Matrix4f())
            boneInfoMap.forEach { (name, info) ->
                val bone = find(rootBone, name) ?: return@forEach
                bone.worldTransform.invert(info.offsetMatrix)
                bone.inverseBindMatrix.set(info.offsetMatrix)
            }
        }
        return ModelData(parts, rootBone?.let(::boneData), boneNames.size, embedded)
    }

    private fun find(node: Bone, name: String): Bone? {
        if (node.name == name) return node
        for (child in node.children) find(child, name)?.let { return it }
        return null
    }

    private fun boneData(bone: Bone): BoneData =
        BoneData(bone.index, bone.name, Matrix4f(bone.bindLocalTransform), Matrix4f(bone.inverseBindMatrix), bone.children.map(::boneData))

    /** [import] goes above the scene root so the skeleton matches the meshes. */
    private fun buildHierarchy(aiNode: AINode, boneInfoMap: Map<String, BoneInfo>, import: Matrix4f? = null): Bone? {
        val name = BoneNameMapper.map(aiNode.mName().dataString())
        val boneInfo = boneInfoMap[name]
        val localTransform = aiNode.mTransformation().toJomlMatrix()
        if (import != null) import.mul(localTransform, localTransform)

        val bone = Bone(boneInfo?.index ?: -1, name, localTransform)
        boneInfo?.let { bone.inverseBindMatrix.set(it.offsetMatrix) }
        for (i in 0 until aiNode.mNumChildren()) {
            val children = aiNode.mChildren() ?: continue
            buildHierarchy(AINode.create(children.get(i)), boneInfoMap)?.let(bone::addChild)
        }
        return if (bone.index != -1 || bone.children.isNotEmpty()) bone else null
    }

    private fun processNode(
        node: AINode,
        scene: AIScene,
        parentTransform: Matrix4f,
        parts: MutableList<PartData>,
        filePath: String,
        boneInfoMap: Map<String, BoneInfo>,
        embedded: MutableMap<Int, ByteArray>,
    ) {
        val nodeTransform = parentTransform.mul(node.mTransformation().toJomlMatrix(), Matrix4f())
        for (i in 0 until node.mNumMeshes()) {
            val nodeMeshes = node.mMeshes() ?: continue
            val sceneMesh = scene.mMeshes() ?: continue
            val mesh = AIMesh.create(sceneMesh.get(nodeMeshes.get(i)))
            parts.add(processMesh(mesh, scene, nodeTransform, filePath, boneInfoMap, embedded))
        }
        for (i in 0 until node.mNumChildren()) {
            val children = node.mChildren() ?: continue
            processNode(AINode.create(children.get(i)), scene, nodeTransform, parts, filePath, boneInfoMap, embedded)
        }
    }

    private fun processMesh(
        mesh: AIMesh,
        scene: AIScene,
        transform: Matrix4f,
        filePath: String,
        boneInfoMap: Map<String, BoneInfo>,
        embedded: MutableMap<Int, ByteArray>,
    ): PartData {
        val material = if (mesh.mMaterialIndex() >= 0) {
            val materials = scene.mMaterials() ?: throw RuntimeException("Error loading model: " + aiGetErrorString())
            readMaterial(AIMaterial.create(materials.get(mesh.mMaterialIndex())), filePath)
        } else MaterialData()
        material.textures.filter { it.startsWith("*") }.forEach { ref ->
            val index = ref.substring(1).toIntOrNull() ?: return@forEach
            if (index !in embedded) embeddedImage(scene, index)?.let { embedded[index] = it }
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
            val p = transform.transformPosition(Vector3f(vertex.x(), vertex.y(), vertex.z()))
            vertices[v * 3] = p.x; vertices[v * 3 + 1] = p.y; vertices[v * 3 + 2] = p.z

            mesh.mNormals()?.get(v)?.let { normal ->
                val n = transform.transformDirection(Vector3f(normal.x(), normal.y(), normal.z()))
                if (n.lengthSquared() > 0f) n.normalize()
                normals[v * 3] = n.x; normals[v * 3 + 1] = n.y; normals[v * 3 + 2] = n.z
            }
            mesh.mTangents()?.get(v)?.let { tangent ->
                val t = transform.transformDirection(Vector3f(tangent.x(), tangent.y(), tangent.z()))
                if (t.lengthSquared() > 0f) t.normalize()
                tangents[v * 3] = t.x; tangents[v * 3 + 1] = t.y; tangents[v * 3 + 2] = t.z
            }
            val meshColors = mesh.mColors(0)
            if (meshColors != null) {
                val color = meshColors.get(v)
                colors[v * 4] = color.r(); colors[v * 4 + 1] = color.g(); colors[v * 4 + 2] = color.b(); colors[v * 4 + 3] = color.a()
            } else {
                colors[v * 4] = 1f; colors[v * 4 + 1] = 1f; colors[v * 4 + 2] = 1f; colors[v * 4 + 3] = 1f
            }
            mesh.mTextureCoords(0)?.get(v)?.let { texCoords[v * 2] = it.x(); texCoords[v * 2 + 1] = it.y() }
            mesh.mTextureCoords(1)?.get(v)?.let { texCoords1[v * 2] = it.x(); texCoords1[v * 2 + 1] = it.y() }
        }

        for (b in 0 until mesh.mNumBones()) {
            val bones = mesh.mBones() ?: continue
            val bone = AIBone.create(bones.get(b))
            val boneIndex = boneInfoMap[BoneNameMapper.map(bone.mName().dataString())]?.index ?: b
            for (w in 0 until bone.mNumWeights()) {
                val weight = bone.mWeights().get(w)
                val vertexId = weight.mVertexId()
                for (slot in 0 until 4) {
                    if (weights[vertexId * 4 + slot] == 0f) {
                        joints[vertexId * 4 + slot] = boneIndex
                        weights[vertexId * 4 + slot] = weight.mWeight()
                        break
                    }
                }
            }
        }

        val indices = IntArray(mesh.mNumFaces() * 3)
        var indexPtr = 0
        for (f in 0 until mesh.mNumFaces()) {
            val face = mesh.mFaces().get(f)
            for (ind in 0 until face.mNumIndices()) indices[indexPtr++] = face.mIndices().get(ind)
        }
        // All-zero normals in the file survive GenSmoothNormals, which only fills meshes without any.
        val meshNormals = if (MeshNormals.needsRegeneration(normals)) MeshNormals.smooth(vertices, indices) else normals
        return PartData(mesh.mName().dataString(), vertices, texCoords, texCoords1, meshNormals, tangents, colors, joints, weights, indices, material)
    }

    private fun readMaterial(material: AIMaterial, filePath: String): MaterialData {
        var name = ""
        AIString.calloc().use { s -> if (aiGetMaterialString(material, AI_MATKEY_NAME, 0, 0, s) == aiReturn_SUCCESS) name = s.dataString() }
        // glTF's baseColorFactor multiplies the texture; OBJ and FBX diffuse colours stay ignored. glTF factors are
        // linear and Material colours sRGB, so the colour channels are converted; alpha stays as is.
        val baseColor = Vector4f(1f)
        val emissive = Vector3f(0f)
        if (AssimpLoader.isGltf(filePath)) {
            AIColor4D.calloc().use { c ->
                if (aiGetMaterialColor(material, AI_MATKEY_BASE_COLOR, aiTextureType_NONE, 0, c) == aiReturn_SUCCESS) {
                    baseColor.set(Srgb.toSrgb(c.r()), Srgb.toSrgb(c.g()), Srgb.toSrgb(c.b()), c.a())
                }
                if (aiGetMaterialColor(material, AI_MATKEY_COLOR_EMISSIVE, aiTextureType_NONE, 0, c) == aiReturn_SUCCESS) {
                    emissive.set(Srgb.toSrgb(c.r()), Srgb.toSrgb(c.g()), Srgb.toSrgb(c.b()))
                }
            }
        }
        var doubleSided = false
        val twoSided = IntArray(1)
        if (aiGetMaterialIntegerArray(material, AI_MATKEY_TWOSIDED, 0, 0, twoSided, intArrayOf(1)) == aiReturn_SUCCESS) doubleSided = twoSided[0] != 0
        var alphaMode = AlphaMode.OPAQUE
        AIString.calloc().use { s ->
            if (aiGetMaterialString(material, AI_MATKEY_GLTF_ALPHAMODE, 0, 0, s) == aiReturn_SUCCESS) {
                alphaMode = runCatching { AlphaMode.valueOf(s.dataString()) }.getOrDefault(AlphaMode.OPAQUE)
            }
        }
        var alphaCutoff = 0.5f
        val cutoff = FloatArray(1)
        if (aiGetMaterialFloatArray(material, AI_MATKEY_GLTF_ALPHACUTOFF, 0, 0, cutoff, intArrayOf(1)) == aiReturn_SUCCESS) alphaCutoff = cutoff[0]

        fun ref(vararg types: Int): String? = types.asList().firstNotNullOfOrNull { textureRef(material, it) }
        return MaterialData(
            name = name,
            baseColor = baseColor,
            emissive = emissive,
            doubleSided = doubleSided,
            alphaMode = alphaMode,
            alphaCutoff = alphaCutoff,
            baseColorTexture = ref(aiTextureType_DIFFUSE, aiTextureType_BASE_COLOR),
            normalMap = ref(aiTextureType_NORMALS),
            metallicRoughnessTexture = ref(aiTextureType_METALNESS, aiTextureType_UNKNOWN),
            aoTexture = ref(aiTextureType_AMBIENT_OCCLUSION, aiTextureType_LIGHTMAP),
            emissiveTexture = ref(aiTextureType_EMISSIVE),
        )
    }

    /** `*N` for an embedded texture. */
    private fun textureRef(material: AIMaterial, type: Int): String? = AIString.calloc().use { path ->
        val result = aiGetMaterialTexture(material, type, 0, path, null as IntBuffer?, null, null, null, null, null)
        if (result != aiReturn_SUCCESS) null else path.dataString().ifEmpty { null }
    }

    private fun embeddedImage(scene: AIScene, index: Int): ByteArray? {
        val textures = scene.mTextures() ?: return null
        if (index !in 0 until scene.mNumTextures()) return null
        val data = AITexture.create(textures.get(index)).pcDataCompressed()
        return ByteArray(data.remaining()).also { data.duplicate().get(it) }
    }
}
