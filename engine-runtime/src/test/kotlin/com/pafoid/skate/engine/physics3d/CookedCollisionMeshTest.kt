package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.architecture.MainSources
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.MaterialData
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.cooked.PartData
import com.pafoid.skate.engine.assets.loaders.ModelCooker
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class CookedCollisionMeshTest {
    @TempDir
    lateinit var dir: File

    @AfterEach
    fun tearDown() {
        CollisionMeshes.source = CollisionMeshSource.NONE
    }

    /** A 20 m quad 2 m up (node translation), in a project, with its `.meta` scaling the model by [scale]. */
    private fun quadModel(project: File, scale: Float = 1f): File {
        val model = File(project, "Assets/Models/ramp.gltf").apply {
            parentFile.mkdirs()
            writeText(quadGltf(size = 10f, height = 2f))
        }
        AssetRegistry(project).scan()
        if (scale != 1f) {
            val meta = AssetMeta.read(model).orFail()
            AssetMeta.write(model, ModelImportSettings(scale = scale).applyTo(meta))
        }
        return model
    }

    private fun corners(mesh: ColliderShape.TriangleMesh) =
        mesh.indices.map { mesh.vertices[it] }.map { listOf(it.x, it.y, it.z) }.sortedWith(compareBy({ it[0] }, { it[1] }, { it[2] }))

    @Test
    fun Assimp_AppliesTheMetaImportTransformLikeTheRenderPath() {
        val mesh = AssimpCollisionMeshReader.read(quadModel(File(dir, "P"), scale = 2f).path)
        assertTrue(mesh.vertices.all { it.y == 4f }, "node translation 2 m, scaled by 2: ${mesh.vertices}")
        assertEquals(20f, mesh.vertices.maxOf { it.x })
    }

    @Test
    fun Cooked_MatchesTheAssimpTriangles_ImportTransformIncluded() {
        val model = quadModel(File(dir, "P"), scale = 2f)
        File(CookedModelFormat.cookedPath(model.path)).writeBytes(ModelCooker.cook(model).orFail())

        val cooked = CookedCollisionMeshReader.read(model.path)
        assertNotNull(cooked)
        assertEquals(6, cooked.orFail().indices.size)
        assertEquals(corners(AssimpCollisionMeshReader.read(model.path)), corners(cooked))
    }

    @Test
    fun Cooked_NoCompanionOrAStaleOne_IsNull() {
        val model = quadModel(File(dir, "P"))
        assertNull(CookedCollisionMeshReader.read(model.path))
        val cooked =
            File(CookedModelFormat.cookedPath(model.path)).apply { writeBytes(ModelCooker.cook(model).orFail()) }
        cooked.setLastModified(model.lastModified() - 10_000)
        assertNull(CookedCollisionMeshReader.read(model.path), "a cooked file older than its source is ignored")
    }

    @Test
    fun Triangles_JoinsEveryPart_AndDropsFacesWithoutArea() {
        fun part(positions: FloatArray, indices: IntArray) =
            PartData("p", positions, FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0), FloatArray(0), indices, MaterialData())
        val tri = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        val model = ModelData(
            listOf(part(tri, intArrayOf(0, 2, 1, 0, 0, 0)), part(tri, intArrayOf(0, 1, 2, 0, 1, 7, 2))),
            skeleton = null, boneCount = 0, embedded = emptyMap(),
        )

        val mesh = CookedCollisionMeshReader.triangles(model)
        assertEquals(6, mesh.vertices.size)
        assertEquals(listOf(0, 2, 1, 3, 4, 5), mesh.indices, "degenerate, out-of-range and partial faces dropped")
        assertEquals(Vector3f(1f, 0f, 0f), mesh.vertices[4])
    }

    @Test
    fun ReadModel_PrefersTheCookedModel_AndFallsBackToAssimp() {
        val model = quadModel(File(dir, "P"))
        val fallback = mutableListOf<String>()
        val assimp = { p: String -> fallback += p; ColliderShape.TriangleMesh(emptyList(), emptyList()) }

        ModelCollisionMeshSource.readModel(model.path, assimp)
        assertEquals(listOf(model.path), fallback, "no cooked file: Assimp, as in the editor and older packs")

        File(CookedModelFormat.cookedPath(model.path)).writeBytes(ModelCooker.cook(model).orFail())
        assertEquals(6, ModelCollisionMeshSource.readModel(model.path, assimp).indices.size)
        assertEquals(1, fallback.size, "cooked: Assimp not called")
    }

    @Test
    fun ReadModel_NoCookedFileWhereAssimpIsMissing_FailsWithAReason() {
        val model = quadModel(File(dir, "P"))
        val e = assertThrows(IllegalStateException::class.java) {
            ModelCollisionMeshSource.readModel(model.path) { throw NoClassDefFoundError("org/lwjgl/assimp/Assimp") }
        }
        assertTrue(e.message.orFail().contains("export the game again"), e.message)
    }

    @Test
    fun ExportedPack_BuildsMeshCollidersWithoutAssimp() {
        val project = File(dir, "Game")
        quadModel(project, scale = 2f)
        val guid = AssetRegistry(project).also { it.scan() }.idOf("Assets/Models/ramp.gltf").orFail().value
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"))
        assertTrue(packer.pack(Project(name = "Game", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList()), onlyReferenced = false))
        val bin = File(project, "${AssetsPacker.BUILDS_DIR}/${AssetsPacker.BIN_FILE}").readBytes()
        project.deleteRecursively()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val paths = AssetPaths().apply { pack = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) } }

        mockkObject(AssimpCollisionMeshReader)
        try {
            every { AssimpCollisionMeshReader.read(any()) } throws AssertionError("the game read the model through Assimp")
            CollisionMeshes.source = PackedGuids.collisionMeshSource(paths)

            val mesh = CollisionMeshes.get(guid)
            assertNotNull(mesh, "${CollisionMeshes.drainFailures()}")
            assertEquals(6, mesh.orFail().indices.size)
            assertTrue(mesh.vertices.all { it.y == 4f }, "the .meta import transform is baked in: ${mesh.vertices}")
            verify(exactly = 0) { AssimpCollisionMeshReader.read(any()) }
        } finally {
            unmockkObject(AssimpCollisionMeshReader)
        }
    }

    @Test
    fun CookedReader_ImportsNoAssimp() {
        val source = MainSources.file("engine/physics3d/CookedCollisionMeshReader.kt").readLines()
        assertEquals(emptyList<String>(), source.filter { it.startsWith("import") && it.contains("ssimp") })
    }

    private fun quadGltf(size: Float, height: Float): String {
        val positions = floatArrayOf(-size, 0f, -size, size, 0f, -size, size, 0f, size, -size, 0f, size)
        val indices = shortArrayOf(0, 2, 1, 0, 3, 2)
        val buffer = ByteBuffer.allocate(positions.size * 4 + indices.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        positions.forEach { buffer.putFloat(it) }
        indices.forEach { buffer.putShort(it) }
        val data = Base64.getEncoder().encodeToString(buffer.array())
        return """
            {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],
             "nodes":[{"mesh":0,"translation":[0,$height,0]}],
             "meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1}]}],
             "buffers":[{"byteLength":${buffer.capacity()},"uri":"data:application/octet-stream;base64,$data"}],
             "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":48},{"buffer":0,"byteOffset":48,"byteLength":12}],
             "accessors":[
               {"bufferView":0,"componentType":5126,"count":4,"type":"VEC3","min":[-$size,0,-$size],"max":[$size,0,$size]},
               {"bufferView":1,"componentType":5123,"count":6,"type":"SCALAR"}]}
        """.trimIndent()
    }
}
