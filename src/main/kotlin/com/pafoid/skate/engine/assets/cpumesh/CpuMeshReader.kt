package com.pafoid.skate.engine.assets.cpumesh

import com.pafoid.skate.engine.assets.loaders.toJomlMatrix
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.assimp.AIMaterial
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.AINode
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.AIString
import org.lwjgl.assimp.Assimp.AI_MATKEY_NAME
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiGetMaterialString
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiProcess_FlipUVs
import org.lwjgl.assimp.Assimp.aiProcess_GenSmoothNormals
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import org.lwjgl.assimp.Assimp.aiReturn_SUCCESS

/**
 * Reads a model file into a [CpuMesh] (AST-63), CPU only (no GL, any thread). Node transforms and the import settings'
 * scale and up axis are baked in, and normals and UVs are imported the way `AssimpLoader` does, so the result lines up
 * with the rendered model.
 */
object CpuMeshReader {
    private const val FLAGS = aiProcess_GenSmoothNormals or aiProcess_Triangulate or aiProcess_FlipUVs or aiProcess_JoinIdenticalVertices

    private class Builder {
        val positions = FloatList()
        val normals = FloatList()
        val uvs = FloatList()
        val indices = ArrayList<Int>()
        val slots = ArrayList<Int>()
    }

    fun read(file: String): CpuMesh {
        val scene = aiImportFile(file, FLAGS) ?: error("cannot read model $file: ${aiGetErrorString()}")
        try {
            val out = Builder()
            val root = scene.mRootNode() ?: error("model $file has no root node")
            collect(root, scene, ModelImportSettings.forPath(file).rootTransform(), out)
            return CpuMesh(
                out.positions.toArray(), out.normals.toArray(), out.uvs.toArray(),
                out.indices.toIntArray(), out.slots.toIntArray(), materialNames(scene),
            )
        } finally {
            aiReleaseImport(scene)
        }
    }

    private fun collect(node: AINode, scene: AIScene, parent: Matrix4f, out: Builder) {
        val transform = parent.mul(node.mTransformation().toJomlMatrix(), Matrix4f())
        val meshes = scene.mMeshes()
        val nodeMeshes = node.mMeshes()
        if (meshes != null && nodeMeshes != null) {
            for (i in 0 until node.mNumMeshes()) addMesh(AIMesh.create(meshes.get(nodeMeshes.get(i))), transform, out)
        }
        val children = node.mChildren() ?: return
        for (i in 0 until node.mNumChildren()) collect(AINode.create(children.get(i)), scene, transform, out)
    }

    private fun addMesh(mesh: AIMesh, transform: Matrix4f, out: Builder) {
        val base = out.positions.size / 3
        val normalMatrix = transform.normal(Matrix3f())
        val positions = mesh.mVertices()
        val normals = mesh.mNormals()
        val uvs = mesh.mTextureCoords(0)
        val p = Vector3f()
        for (v in 0 until mesh.mNumVertices()) {
            val src = positions.get(v)
            transform.transformPosition(p.set(src.x(), src.y(), src.z()))
            out.positions.add(p.x, p.y, p.z)
            val n = normals?.get(v)
            if (n != null) normalMatrix.transform(p.set(n.x(), n.y(), n.z())).normalize() else p.set(0f, 1f, 0f)
            if (!p.isFinite) p.set(0f, 1f, 0f)
            out.normals.add(p.x, p.y, p.z)
            val uv = uvs?.get(v)
            out.uvs.add(uv?.x() ?: 0f, uv?.y() ?: 0f)
        }
        val faces = mesh.mFaces()
        val slot = mesh.mMaterialIndex()
        for (f in 0 until mesh.mNumFaces()) {
            val face = faces.get(f)
            if (face.mNumIndices() != 3) continue // points and lines left after triangulation
            val ids = face.mIndices()
            for (k in 0 until 3) out.indices += base + ids.get(k)
            out.slots += slot
        }
    }

    private fun materialNames(scene: AIScene): List<String> {
        val materials = scene.mMaterials() ?: return emptyList()
        return List(scene.mNumMaterials()) { i ->
            AIString.calloc().use { name ->
                if (aiGetMaterialString(AIMaterial.create(materials.get(i)), AI_MATKEY_NAME, 0, 0, name) == aiReturn_SUCCESS) name.dataString() else ""
            }
        }
    }

    private class FloatList {
        private var data = FloatArray(256)
        var size = 0
            private set

        fun add(vararg values: Float) {
            if (size + values.size > data.size) data = data.copyOf(maxOf(data.size * 2, size + values.size))
            values.copyInto(data, size)
            size += values.size
        }

        fun toArray(): FloatArray = data.copyOf(size)
    }
}
