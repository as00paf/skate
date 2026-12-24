package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.assimp.AIMaterial
import org.lwjgl.assimp.AIMesh
import org.lwjgl.assimp.AIString
import org.lwjgl.assimp.Assimp.AI_MATKEY_NAME
import org.lwjgl.assimp.Assimp.aiGetMaterialString
import org.lwjgl.assimp.Assimp.aiImportFile
import org.lwjgl.assimp.Assimp.aiReleaseImport
import java.io.File

class FoliageModelsTest {
    private class Imported(val triangles: Int, val materials: List<String>, val colored: Boolean, val trunkStill: Boolean, val leavesFlutter: Boolean)

    private fun import(reference: String): Imported {
        val file = EngineDefaultResolver().resolve(reference)
        assertNotNull(file, reference)
        val scene = aiImportFile(file.orFail().path, AssimpLoader.IMPORT_FLAGS)
            ?: error("Assimp cannot read $reference")
        try {
            var triangles = 0
            var colored = true
            var trunkStill = true
            var leavesFlutter = true
            val materials = List(scene.mNumMaterials()) { i ->
                val material = AIMaterial.create(scene.mMaterials().orFail().get(i))
                AIString.calloc().use { name ->
                    aiGetMaterialString(material, AI_MATKEY_NAME, 0, 0, name)
                    name.dataString()
                }
            }
            for (m in 0 until scene.mNumMeshes()) {
                val mesh = AIMesh.create(scene.mMeshes().orFail().get(m))
                triangles += mesh.mNumFaces()
                val colors = mesh.mColors(0)
                if (colors == null) { colored = false; continue }
                val bark = materials[mesh.mMaterialIndex()] == "Bark"
                for (v in 0 until mesh.mNumVertices()) {
                    val c = colors.get(v)
                    if (bark && (c.r() != 0f || c.g() != 0f)) trunkStill = false
                    if (!bark && c.g() <= 0f) leavesFlutter = false
                }
            }
            return Imported(triangles, materials, colored, trunkStill, leavesFlutter)
        } finally {
            aiReleaseImport(scene)
        }
    }

    @Test
    fun TreesAndBush_Import_WithTheWindConvention() {
        for (ref in EngineDefaults.Foliage.MODELS) {
            val model = import(ref)
            assertTrue(model.colored, "$ref has COLOR_0")
            assertTrue(model.trunkStill, "$ref: bark has no branch or flutter weight")
            assertTrue(model.leavesFlutter, "$ref: leaves flutter")
            assertTrue(model.triangles in 20..600, "$ref is low poly: ${model.triangles}")
            assertTrue("Leaves" in model.materials, "$ref: ${model.materials}")
        }
        assertEquals(listOf("Bark", "Leaves"), import(EngineDefaults.Foliage.TREE_ROUND_LOD0).materials.take(2))
    }

    @Test
    fun SecondLods_AreCoarser() {
        assertTrue(import(EngineDefaults.Foliage.TREE_ROUND_LOD1).triangles < import(EngineDefaults.Foliage.TREE_ROUND_LOD0).triangles)
        assertTrue(import(EngineDefaults.Foliage.TREE_PINE_LOD1).triangles < import(EngineDefaults.Foliage.TREE_PINE_LOD0).triangles)
    }

    @Test
    fun ModelsShipTheirCc0Notice() {
        val license = File(EngineDefaultResolver().engineAssetsDir, "Models/Foliage/LICENSE.txt").readText()
        assertTrue("CC0 1.0" in license)
        EngineDefaults.Foliage.MODELS.forEach { assertTrue(it.substringAfterLast('/') in license, it) }
    }
}
