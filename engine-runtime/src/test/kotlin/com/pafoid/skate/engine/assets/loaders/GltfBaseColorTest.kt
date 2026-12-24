package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.animation.CombatClips
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.gltf.GlbMesh
import com.pafoid.skate.engine.assets.gltf.GlbWriter
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GltfBaseColorTest {
    private companion object {
        val QUATERNIUS = CombatClips.SOURCE
    }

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

    private fun assertColour(expected: Vector4f, actual: Vector4f, tolerance: Float = 1e-4f) {
        assertTrue(expected.equals(actual, tolerance), "expected $expected, got $actual")
    }

    private fun factor(file: File): List<Float> {
        val bytes = file.readBytes()
        val length = ByteBuffer.wrap(bytes, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val json = Json.parseToJsonElement(String(bytes, 20, length, Charsets.UTF_8)).jsonObject
        val material = json["materials"].orFail().jsonArray[0].jsonObject["pbrMetallicRoughness"].orFail().jsonObject
        return material["baseColorFactor"].orFail().jsonArray.map { it.jsonPrimitive.float }
    }

    @Test
    fun Glb_BaseColorFactor_IsTheMaterialColour_InSrgb() {
        val file = File(dir, "leaf.glb")
        GlbWriter.write(file, "leaf", listOf(GlbMesh("Leaves", triangle, up, floatArrayOf(), intArrayOf(0, 1, 2), floatArrayOf(0.2f, 0.5f, 0.1f, 0.8f))))
        val material = load(file.path).mesh.single().material
        assertEquals("Leaves", material.name)
        assertColour(Vector4f(0.2f, 0.5f, 0.1f, 0.8f), material.baseColor)
    }

    @Test
    fun GlbWriter_StoresTheFactorLinear_AlphaUnchanged() {
        val file = File(dir, "grey.glb")
        GlbWriter.write(file, "grey", listOf(GlbMesh("Grey", triangle, up, floatArrayOf(), intArrayOf(0, 1, 2), floatArrayOf(0.5f, 1f, 0f, 0.5f))))
        val f = factor(file)
        assertEquals(0.2140f, f[0], 1e-4f, "sRGB 0.5 is linear 0.214")
        assertEquals(1f, f[1], 1e-6f)
        assertEquals(0f, f[2], 1e-6f)
        assertEquals(0.5f, f[3], 1e-6f, "alpha is not a colour channel")
    }

    @Test
    fun ReadWriteRead_KeepsTheSrgbColour() {
        val quaternius = load(EngineDefaultResolver().resolve(QUATERNIUS).orFail().path).mesh
            .map { it.material }.first { it.name == "M_Main" }
        val copy = File(dir, "copy.glb")
        GlbWriter.write(copy, "copy", listOf(GlbMesh("M_Main", triangle, up, floatArrayOf(), intArrayOf(0, 1, 2),
            floatArrayOf(quaternius.baseColor.x, quaternius.baseColor.y, quaternius.baseColor.z, quaternius.baseColor.w))))
        assertColour(quaternius.baseColor, load(copy.path).mesh.single().material.baseColor)
    }

    @Test
    fun Quaternius_MMain_LinearFactor_ReadsAsSrgb() {
        val main = load(EngineDefaultResolver().resolve(QUATERNIUS).orFail().path).mesh
            .map { it.material }.first { it.name == "M_Main" }
        assertColour(Vector4f(0.9059f, 0.6667f, 0.2275f, 1f), main.baseColor, 1e-3f)
    }

    @Test
    fun Gltf_EmissiveFactor_ReadsAsSrgb() {
        val file = File(dir, "glow.gltf")
        val bin = ByteBuffer.allocate(36 + 12).order(ByteOrder.LITTLE_ENDIAN)
        triangle.forEach(bin::putFloat); intArrayOf(0, 1, 2).forEach(bin::putInt)
        File(dir, "glow.bin").writeBytes(bin.array())
        file.writeText("""
            {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
             "meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1,"material":0}]}],
             "materials":[{"name":"Glow","emissiveFactor":[0.2140,1.0,0.0]}],
             "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                          {"bufferView":1,"componentType":5125,"count":3,"type":"SCALAR"}],
             "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":12}],
             "buffers":[{"uri":"glow.bin","byteLength":48}]}
        """.trimIndent())
        val emissive = load(file.path).mesh.single().material.emissiveFactor
        assertTrue(Vector3f(0.5f, 1f, 0f).equals(emissive, 1e-3f), "emissive $emissive")
    }

    @Test
    fun BundledTree_LeavesAreGreen_BarkIsBrown() {
        val tree = load(EngineDefaultResolver().resolve(EngineDefaults.Foliage.TREE_ROUND_LOD0).orFail().path)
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
