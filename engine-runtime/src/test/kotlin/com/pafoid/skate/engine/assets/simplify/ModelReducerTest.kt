package com.pafoid.skate.engine.assets.simplify

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.assimp.AIBone
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiReleaseImport
import java.io.File

class ModelReducerTest {

    private fun copy(name: String, dir: File): File = File("assets/Models/$name").copyTo(File(dir, name))

    private fun triangles(file: File): Int {
        val scene = aiImportFile(file.absolutePath, ModelReducer.IMPORT_FLAGS).orFail()
        try {
            return (0 until scene.mNumMeshes()).sumOf { AIMesh.create(scene.mMeshes().orFail().get(it)).mNumFaces() }
        } finally {
            aiReleaseImport(scene)
        }
    }

    @Test
    fun Reduce_WritesAHalfSizeGlbWithTheSourceImportSettings(@TempDir dir: File) {
        val source = copy("sphere.obj", dir)
        AssetMeta.write(source, ModelImportSettings(scale = 0.01f).applyTo(AssetMeta(guid = AssetId.generate(), importer = "model")))
        val target = ModelReducer.reducedFile(source, 0.5f)
        assertEquals("sphere_50pct.glb", target.name)

        val preview = ModelReducer.preview(source, 0.5f)
        assertFalse(target.exists(), "preview writes nothing")
        val result = ModelReducer.reduce(source, target, 0.5f)
        assertEquals(preview, result)

        val original = triangles(source)
        assertEquals(original, result.originalTriangles)
        assertTrue(result.reducedTriangles <= original / 2 && result.reducedTriangles >= original / 2 - 2 * result.meshes.size)
        assertEquals(result.reducedTriangles, triangles(target), "the written file has the reduced triangles")
        assertEquals(0.01f, ModelImportSettings.read(target).scale)
        assertTrue(dir.listFiles().orFail().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun GenerateLods_WritesDecreasingLevels(@TempDir dir: File) {
        val source = copy("bowl.obj", dir)
        val lods = ModelReducer.DEFAULT_LOD_RATIOS.mapIndexed { i, ratio ->
            ModelReducer.lodFile(source, i + 1).let { it to ModelReducer.reduce(source, it, ratio) }
        }
        assertEquals(listOf("bowl_lod1.glb", "bowl_lod2.glb", "bowl_lod3.glb"), lods.map { it.first.name })
        val counts = lods.map { triangles(it.first) }
        assertTrue(counts.zipWithNext().all { (a, b) -> b < a }, "each level is smaller: $counts")
        assertTrue(lods.all { AssetMeta.read(it.first) != null }, "every level gets a sidecar")
    }

    @Test
    fun Reduce_KeepsSkinWeightsOnKeptVertices(@TempDir dir: File) {
        val source = copy("james.glb", dir)
        val target = ModelReducer.reducedFile(source, 0.5f)
        val result = ModelReducer.reduce(source, target, 0.5f)
        assertTrue(result.reducedTriangles < result.originalTriangles)
        val scene = aiImportFile(target.absolutePath, ModelReducer.IMPORT_FLAGS).orFail()
        try {
            var bones = 0
            for (m in 0 until scene.mNumMeshes()) {
                val mesh = AIMesh.create(scene.mMeshes().orFail().get(m))
                for (b in 0 until mesh.mNumBones()) {
                    val bone = AIBone.create(mesh.mBones().orFail().get(b))
                    bones++
                    for (w in 0 until bone.mNumWeights()) assertTrue(bone.mWeights().get(w).mVertexId() < mesh.mNumVertices())
                }
            }
            assertTrue(bones > 0, "the reduced character is still skinned")
        } finally {
            aiReleaseImport(scene)
        }
    }

    @Test
    fun Reduce_RefusesToReplaceTheSourceOrWriteElsewhere(@TempDir dir: File) {
        val source = copy("sphere.obj", dir)
        val glb = File(dir, "sphere.glb")
        assertThrows(IllegalArgumentException::class.java) { ModelReducer.reduce(source, File(dir, "x.obj"), 0.5f) }
        assertThrows(IllegalArgumentException::class.java) { ModelReducer.reduce(source, File(File(dir, "sub"), "x.glb"), 0.5f) }
        assertThrows(IllegalArgumentException::class.java) { ModelReducer.reduce(glb.also { source.copyTo(it) }, glb, 0.5f) }
    }
}
