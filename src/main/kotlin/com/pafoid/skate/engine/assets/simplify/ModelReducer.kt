package com.pafoid.skate.engine.assets.simplify

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import org.lwjgl.assimp.AIBone
import org.lwjgl.assimp.AIColor4D
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.AIScene
import org.lwjgl.assimp.AIVector3D
import org.lwjgl.assimp.AIVertexWeight
import org.lwjgl.assimp.Assimp.AI_MAX_NUMBER_OF_COLOR_SETS
import org.lwjgl.assimp.Assimp.AI_MAX_NUMBER_OF_TEXTURECOORDS
import org.lwjgl.assimp.Assimp.aiExportScene
import org.lwjgl.assimp.Assimp.aiGetErrorString
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiPrimitiveType_TRIANGLE
import org.lwjgl.assimp.Assimp.aiProcess_JoinIdenticalVertices
import org.lwjgl.assimp.Assimp.aiProcess_SortByPType
import org.lwjgl.assimp.Assimp.aiProcess_Triangulate
import org.lwjgl.assimp.Assimp.aiReleaseImport
import org.lwjgl.assimp.Assimp.aiReturn_SUCCESS
import org.lwjgl.system.MemoryUtil.memCopy
import org.lwjgl.system.MemoryUtil.memPutFloat
import org.lwjgl.system.MemoryUtil.memPutInt
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One mesh of a reduced model; [skipped] says why a mesh was kept as it is (null when it was reduced). */
data class MeshReduction(val name: String, val originalTriangles: Int, val reducedTriangles: Int, val skipped: String? = null)

data class ModelReduction(val meshes: List<MeshReduction>, val relativeError: Float) {
    val originalTriangles: Int get() = meshes.sumOf { it.originalTriangles }
    val reducedTriangles: Int get() = meshes.sumOf { it.reducedTriangles }
}

/**
 * The mesh downscaling tool (AST-44): reduces every triangle mesh of a model file to a ratio of its triangles with
 * [MeshSimplifier] and writes the result as `.glb` beside the source. Works on the imported Assimp scene, so
 * materials, texture references, the node hierarchy and skin weights are kept. Meshes with blend shapes are copied
 * unchanged. CPU only and slow on big models: call it off the UI thread.
 */
object ModelReducer {
    const val IMPORT_FLAGS = aiProcess_Triangulate or aiProcess_JoinIdenticalVertices or aiProcess_SortByPType
    val DEFAULT_LOD_RATIOS = listOf(0.5f, 0.25f, 0.125f)

    /** What [reduce] would do, without writing anything (the editor's preview numbers). */
    fun preview(source: File, ratio: Float, maxRelativeError: Float = Float.MAX_VALUE): ModelReduction =
        withScene(source) { scene -> process(scene, ratio, maxRelativeError, write = false) }

    /** Writes the reduced copy of [source] to [target] (`.glb`, same folder) with the source's import settings. */
    fun reduce(source: File, target: File, ratio: Float, maxRelativeError: Float = Float.MAX_VALUE): ModelReduction {
        require(target.extension.equals("glb", ignoreCase = true)) { "The reduced model is written as .glb: $target" }
        require(target.absoluteFile.parentFile == source.absoluteFile.parentFile) {
            "Write the reduced model beside its source so its texture paths still resolve: $target"
        }
        require(target.absoluteFile != source.absoluteFile) { "The reduced model must not replace its source" }
        return withScene(source) { scene ->
            val result = process(scene, ratio, maxRelativeError, write = true)
            export(scene, target)
            writeSidecar(source, target)
            result
        }
    }

    /** Writes `<name>_lod1.glb`, `_lod2`, ... beside [source], one per ratio of [ratios]. */
    fun generateLods(source: File, ratios: List<Float> = DEFAULT_LOD_RATIOS): List<Pair<File, ModelReduction>> =
        ratios.mapIndexed { i, ratio -> lodFile(source, i + 1).let { it to reduce(source, it, ratio) } }

    fun lodFile(source: File, level: Int): File = File(source.absoluteFile.parentFile, "${source.nameWithoutExtension}_lod$level.glb")

    /** `<name>_<percent>pct.glb` beside [source], for example `bowl_50pct.glb`. */
    fun reducedFile(source: File, ratio: Float): File =
        File(source.absoluteFile.parentFile, "${source.nameWithoutExtension}_${Math.round(ratio * 100)}pct.glb")

    private fun <T> withScene(source: File, block: (AIScene) -> T): T {
        require(source.isFile) { "Model not found: $source" }
        val scene = aiImportFile(source.absolutePath, IMPORT_FLAGS)
            ?: throw IllegalArgumentException("Cannot read model $source: ${aiGetErrorString()}")
        try {
            return block(scene)
        } finally {
            aiReleaseImport(scene)
        }
    }

    private fun process(scene: AIScene, ratio: Float, maxRelativeError: Float, write: Boolean): ModelReduction {
        val pointers = scene.mMeshes() ?: return ModelReduction(emptyList(), 0f)
        var error = 0f
        val meshes = (0 until scene.mNumMeshes()).map { i ->
            val mesh = AIMesh.create(pointers.get(i))
            val name = mesh.mName().dataString().ifBlank { "mesh$i" }
            val triangles = mesh.mNumFaces()
            when {
                mesh.mPrimitiveTypes() and aiPrimitiveType_TRIANGLE == 0 -> MeshReduction(name, 0, 0, "not triangles")
                mesh.mNumAnimMeshes() > 0 -> MeshReduction(name, triangles, triangles, "has blend shapes")
                else -> {
                    val result = MeshSimplifier.simplify(positionsOf(mesh), indicesOf(mesh), MeshSimplifier.targetFor(triangles, ratio), maxRelativeError)
                    error = maxOf(error, result.relativeError)
                    if (write) rewrite(mesh, result.indices)
                    MeshReduction(name, triangles, result.triangleCount)
                }
            }
        }
        return ModelReduction(meshes, error)
    }

    private fun positionsOf(mesh: AIMesh): FloatArray {
        val v = mesh.mVertices()
        return FloatArray(mesh.mNumVertices() * 3).also { out ->
            for (i in 0 until mesh.mNumVertices()) v.get(i).let { out[i * 3] = it.x(); out[i * 3 + 1] = it.y(); out[i * 3 + 2] = it.z() }
        }
    }

    private fun indicesOf(mesh: AIMesh): IntArray {
        val faces = mesh.mFaces()
        val out = ArrayList<Int>(mesh.mNumFaces() * 3)
        for (f in 0 until mesh.mNumFaces()) {
            val face = faces.get(f)
            if (face.mNumIndices() != 3) continue
            val idx = face.mIndices()
            out += idx.get(0); out += idx.get(1); out += idx.get(2)
        }
        return out.toIntArray()
    }

    /** Shrinks [mesh] in place to [indices]: only counts go down, so Assimp still frees the same allocations. */
    private fun rewrite(mesh: AIMesh, indices: IntArray) {
        val vertexCount = mesh.mNumVertices()
        val newIndex = IntArray(vertexCount) { -1 }
        for (i in indices) newIndex[i] = 0
        var kept = 0
        for (v in 0 until vertexCount) if (newIndex[v] == 0) newIndex[v] = kept++

        val arrays = ArrayList<Pair<Long, Int>>()
        arrays += mesh.mVertices().address() to AIVector3D.SIZEOF
        mesh.mNormals()?.let { arrays += it.address() to AIVector3D.SIZEOF }
        mesh.mTangents()?.let { arrays += it.address() to AIVector3D.SIZEOF }
        mesh.mBitangents()?.let { arrays += it.address() to AIVector3D.SIZEOF }
        for (ch in 0 until AI_MAX_NUMBER_OF_TEXTURECOORDS) mesh.mTextureCoords(ch)?.let { arrays += it.address() to AIVector3D.SIZEOF }
        for (ch in 0 until AI_MAX_NUMBER_OF_COLOR_SETS) mesh.mColors(ch)?.let { arrays += it.address() to AIColor4D.SIZEOF }
        // Ascending order keeps each destination at or before its source, so the copy works in place.
        for (v in 0 until vertexCount) {
            val n = newIndex[v]
            if (n < 0 || n == v) continue
            for ((base, size) in arrays) memCopy(base + v.toLong() * size, base + n.toLong() * size, size.toLong())
        }

        val faces = mesh.mFaces()
        for (t in 0 until indices.size / 3) {
            val idx = faces.get(t).mIndices()
            for (k in 0..2) idx.put(k, newIndex[indices[t * 3 + k]])
        }
        AIMesh.nmNumFaces(mesh.address(), indices.size / 3)

        mesh.mBones()?.let { bones ->
            for (b in 0 until mesh.mNumBones()) {
                val bone = AIBone.create(bones.get(b))
                val weights = bone.mWeights()
                var w = 0
                for (j in 0 until bone.mNumWeights()) {
                    val src = weights.get(j)
                    val id = newIndex[src.mVertexId()]
                    if (id < 0) continue
                    val weight = src.mWeight()
                    val dst = weights.get(w++).address()
                    memPutInt(dst + AIVertexWeight.MVERTEXID, id)
                    memPutFloat(dst + AIVertexWeight.MWEIGHT, weight)
                }
                AIBone.nmNumWeights(bone.address(), w)
            }
        }
        AIMesh.nmNumVertices(mesh.address(), kept)
    }

    private fun export(scene: AIScene, target: File) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        val status = aiExportScene(scene, "glb2", tmp.absolutePath, 0)
        if (status != aiReturn_SUCCESS || !tmp.isFile) {
            tmp.delete()
            throw IllegalStateException("Cannot write $target: ${aiGetErrorString()}")
        }
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun writeSidecar(source: File, target: File) {
        val meta = AssetMeta.read(target) ?: AssetMeta(guid = AssetId.generate(), importer = AssetMeta.importerFor(target))
        AssetMeta.write(target, ModelImportSettings.read(source).applyTo(meta))
    }
}
