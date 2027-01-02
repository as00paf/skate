package com.pafoid.skate.engine.assets.cpumesh

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

class ModelCpuMeshesTest {
    @TempDir
    lateinit var dir: File

    @AfterEach
    fun tearDown() {
        ModelCpuMeshes.source = CpuMeshSource.NONE
        ModelCpuMeshes.budgetBytes = 16L * 1024 * 1024
    }

    /** A unit cube, one UV island per face (seams), top faces in material `Lid`; [open] leaves out the top. */
    private fun cube(name: String = "cube", open: Boolean = false): File {
        File(dir, "$name.mtl").writeText("newmtl Wood\nKd 1 1 1\nnewmtl Lid\nKd 1 0 0\n")
        val faces = buildString {
            append("usemtl Wood\n")
            append("f 1/1 2/2 3/3 4/4\nf 5/1 8/2 7/3 6/4\nf 1/1 5/2 6/3 2/4\nf 2/1 6/2 7/3 3/4\nf 4/1 3/2 7/3 8/4\n")
            if (!open) append("usemtl Lid\nf 1/1 4/2 8/3 5/4\n")
        }
        return File(dir, "$name.obj").apply {
            writeText(
                "mtllib $name.mtl\n" +
                    "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nv 0 0 1\nv 1 0 1\nv 1 1 1\nv 0 1 1\n" +
                    "vt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\n" + faces,
            )
        }
    }

    @Test
    fun Reader_GivesPositionsNormalsUvsAndMaterialSlots() {
        val mesh = CpuMeshReader.read(cube().path)
        assertEquals(12, mesh.triangleCount)
        assertTrue(mesh.vertexCount > 8, "UV seams and flat faces keep split vertices: ${mesh.vertexCount}")
        assertTrue(mesh.watertight)
        for (v in 0 until mesh.vertexCount) {
            val n = mesh.normals
            assertEquals(1f, sqrt(n[v * 3] * n[v * 3] + n[v * 3 + 1] * n[v * 3 + 1] + n[v * 3 + 2] * n[v * 3 + 2]), 1e-4f)
            assertTrue(mesh.uvs[v * 2] in 0f..1f && mesh.uvs[v * 2 + 1] in 0f..1f)
        }
        val lid = mesh.materials.indexOf("Lid")
        assertTrue(lid >= 0, "${mesh.materials}")
        assertEquals(2, mesh.triangleMaterials.count { it == lid })
        assertEquals(10, mesh.triangleMaterials.count { mesh.materials[it] == "Wood" })
    }

    @Test
    fun OpenMesh_IsNotWatertight() {
        assertFalse(CpuMeshReader.read(cube("box", open = true).path).watertight)
        val square = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f)
        assertFalse(CpuMesh.isWatertight(square, intArrayOf(0, 1, 2)))
        assertFalse(CpuMesh.isWatertight(square, intArrayOf()))
        val tetra = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 1f, 1f, 1f)
        val closed = intArrayOf(0, 2, 1, 0, 1, 3, 0, 3, 2, 1, 2, 3)
        assertTrue(CpuMesh.isWatertight(tetra, closed))
        assertFalse(CpuMesh.isWatertight(tetra, closed + intArrayOf(0, 1, 4)))
    }

    @Test
    fun Reader_AppliesTheImportScale() {
        val file = cube()
        AssetMeta.write(file, AssetMeta(guid = AssetId.generate(), settings = mapOf(ModelImportSettings.SCALE to "2")))
        val max = CpuMeshReader.read(file.path).positions.maxOrNull().orFail()
        assertTrue(abs(max - 2f) < 1e-5f, "scaled like the render path: $max")
    }

    @Test
    fun Cache_ReadsOnce_ByGuidInTheEditor_AndRemembersFailures() {
        val registry = AssetRegistry(dir)
        val guid = registry.register(cube()).value
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(registry, projectPaths())

        val mesh = ModelCpuMeshes.get(guid).orFail()
        assertSame(mesh, ModelCpuMeshes.get(guid))
        assertTrue(mesh.watertight)
        assertEquals(mesh.sizeBytes, ModelCpuMeshes.cachedBytes)
        assertNull(ModelCpuMeshes.get("missing.obj"))
        assertNotNull(ModelCpuMeshes.failure("missing.obj"))
        assertNull(ModelCpuMeshes.get(""))
    }

    @Test
    fun Editor_ReadsAModelGivenByItsAbsoluteProjectPath() {
        val registry = AssetRegistry(dir)
        val model = cube()
        registry.register(model)
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(registry, projectPaths())

        assertTrue(
            ModelCpuMeshes.get(model.absolutePath).orFail().watertight,
            "${ModelCpuMeshes.failure(model.absolutePath)}",
        )
        val outside = File(dir.parentFile, "outside-${dir.name}.obj").apply { writeText("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n"); deleteOnExit() }
        assertNull(ModelCpuMeshes.get(outside.absolutePath), "only models inside the project")
    }

    @Test
    fun Editor_ReadsAProjectModelByItsPath_WithoutSearchingTheProject() {
        val registry = AssetRegistry(dir)
        val model = cube()
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(registry, projectPaths())

        assertNotNull(ModelCpuMeshes.get(model.absolutePath), "${ModelCpuMeshes.failure(model.absolutePath)}")
        assertEquals(0, registry.size, "a search reads every file of the project while the game waits")
    }

    @Test
    fun Editor_ReadsAnEngineDefaultAProjectReferences_ByReferenceAndByTheFileALoadedSceneHolds() {
        val paths = projectPaths()
        ModelCpuMeshes.source = CpuMeshSource.forRegistry(AssetRegistry(dir), paths)
        val references = listOf(EngineDefaults.Models.CUBE, paths.absolute(EngineDefaults.Models.CUBE))

        references.forEach { assertNotNull(ModelCpuMeshes.get(it), "$it: ${ModelCpuMeshes.failure(it)}") }
    }

    private fun projectPaths() = AssetPaths().apply { projectRoot = dir }

    @Test
    fun Cache_DropsTheLeastRecentlyUsed_PastTheBudget() {
        val reads = mutableListOf<String>()
        fun mesh() = CpuMesh(FloatArray(9), FloatArray(9), FloatArray(6), intArrayOf(0, 1, 2), intArrayOf(0), listOf("m"))
        ModelCpuMeshes.source = CpuMeshSource { reads += it; mesh() }
        ModelCpuMeshes.budgetBytes = mesh().sizeBytes * 2

        ModelCpuMeshes.get("a"); ModelCpuMeshes.get("b"); ModelCpuMeshes.get("a"); ModelCpuMeshes.get("c")
        assertEquals(listOf("a", "b", "c"), reads)
        ModelCpuMeshes.get("a")
        ModelCpuMeshes.get("b")
        assertEquals(listOf("a", "b", "c", "b"), reads, "b was the least recently used")
        ModelCpuMeshes.invalidate("a")
        ModelCpuMeshes.get("a")
        assertEquals("a", reads.last())
    }

    @Test
    fun Mesh_ArraysMustAgree() {
        assertThrows<IllegalArgumentException> { CpuMesh(FloatArray(9), FloatArray(6), FloatArray(6), intArrayOf(0, 1, 2), intArrayOf(0), emptyList()) }
        val ok = CpuMesh(FloatArray(9), FloatArray(9), FloatArray(6), intArrayOf(0, 1, 2), intArrayOf(0), emptyList())
        assertArrayEquals(intArrayOf(0, 1, 2), ok.indices)
    }
}
