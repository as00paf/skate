package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.gltf.GlbMesh
import com.pafoid.skate.engine.assets.gltf.GlbWriter
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** AST-67: a glTF material's baseColorFactor becomes the material colour (the bundled trees are not white). */
class GltfBaseColorTest {
    @TempDir
    lateinit var dir: File

    private fun load(path: String): `3dModel` {
        val vao = mockk<VAOLoader>()
        every { vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            MeshPart(vertices = arg(4), indices = arg(3), material = arg(10))
        }
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(path)
    }

    private val triangle = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
    private val up = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)

    @Test
    fun Glb_BaseColorFactor_IsTheMaterialColour() {
        val file = File(dir, "leaf.glb")
        GlbWriter.write(file, "leaf", listOf(GlbMesh("Leaves", triangle, up, floatArrayOf(), intArrayOf(0, 1, 2), floatArrayOf(0.2f, 0.5f, 0.1f, 0.8f))))
        val material = load(file.path).mesh.single().material
        assertEquals("Leaves", material.name)
        assertEquals(Vector4f(0.2f, 0.5f, 0.1f, 0.8f), material.baseColor)
    }

    @Test
    fun BundledTree_LeavesAreGreen_BarkIsBrown() {
        val tree = load(EngineDefaultResolver().resolve(EngineDefaults.Foliage.TREE_ROUND_LOD0)!!.path)
        val leaves = tree.mesh.single { it.material.name == "Leaves" }.material.baseColor
        val bark = tree.mesh.single { it.material.name == "Bark" }.material.baseColor
        assertTrue(leaves.y > leaves.x && leaves.y > leaves.z, "green leaves: $leaves")
        assertTrue(bark.x > bark.y && bark.y > bark.z, "brown bark: $bark")
    }

    @Test
    fun Obj_DiffuseColour_StaysIgnored() {
        File(dir, "red.mtl").writeText("newmtl Red\nKd 1 0 0\n")
        val obj = File(dir, "red.obj").apply { writeText("mtllib red.mtl\nusemtl Red\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n") }
        assertEquals(Vector4f(1f), load(obj.path).mesh.single().material.baseColor, "OBJ models keep the white default")
    }
}
