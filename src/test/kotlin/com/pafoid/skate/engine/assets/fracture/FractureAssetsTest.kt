package com.pafoid.skate.engine.assets.fracture

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** AST-61: `.skfracture` assets load by GUID, hot-reload in the editor and ship in the pack with their model. */
class FractureAssetsTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val modelsDir get() = File(ProjectLayout.assetsDir(projectDir), "Models/crate").also { it.mkdirs() }
    private var now = 0L

    @BeforeEach
    fun setUp() {
        FractureAssets.pollIntervalMs = 0
        FractureAssets.clock = { now }
    }

    @AfterEach
    fun tearDown() {
        FractureAssets.source = FractureAssetSource.NONE
        FractureAssets.pollIntervalMs = 500
        FractureAssets.clock = System::currentTimeMillis
    }

    private fun piece(name: String, volume: Float) = FracturePiece(
        meshPart = name, partIndex = 0, hull = listOf(Vector3f(), Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f)),
        center = Vector3f(0.25f), volume = volume,
    )

    /** A crate model and its `.skfracture`, both registered; returns the fracture file and its GUID. */
    private fun fracture(registry: AssetRegistry, pieces: Int = 2): Pair<File, String> {
        val model = File(modelsDir, "crate.obj").apply { writeText("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n") }
        val modelId = registry.register(model).value
        val data = FractureData(model = modelId, pieces = List(pieces) { piece("Cell_$it", 0.5f) })
        val file = File(modelsDir, "crate.${FractureData.EXTENSION}").apply { writeText(FractureFormat.encode(data)) }
        return file to registry.register(file).value
    }

    @Test
    fun Registry_LoadsAFractureByGuid_AsTheFractureType() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = fracture(registry)
        FractureAssets.source = FractureAssetSource.forRegistry(registry)

        assertEquals("fracture", AssetMeta.read(file)!!.importer)
        val data = FractureAssets.get(guid)!!
        assertEquals(listOf("Cell_0", "Cell_1"), data.pieces.map { it.meshPart })
        assertEquals(1f, data.totalVolume)
        assertTrue(data === FractureAssets.get(guid), "decoded once")
        assertNull(FractureAssets.get(""))
    }

    @Test
    fun BadFiles_AreNullWithAReason() {
        val registry = AssetRegistry(projectDir)
        val newer = File(modelsDir, "newer.${FractureData.EXTENSION}").apply { writeText("{ \"version\": ${FractureData.VERSION + 1} }") }
        val broken = File(modelsDir, "broken.${FractureData.EXTENSION}").apply { writeText("{ \"pieces\": 3 }") }
        FractureAssets.source = FractureAssetSource.forRegistry(registry)
        val newerId = registry.register(newer).value

        assertNull(FractureAssets.get(newerId))
        assertTrue(FractureAssets.failure(newerId)!!.contains("version"), FractureAssets.failure(newerId))
        assertNull(FractureAssets.get(registry.register(broken).value))
        assertNotNull(FractureAssets.failure("8b0c6a5e-0000-4000-8000-000000000000"))
    }

    @Test
    fun HotReload_AChangedFileIsReadAgain_OnceStable() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = fracture(registry, pieces = 2)
        FractureAssets.source = FractureAssetSource.forRegistry(registry)
        assertEquals(2, FractureAssets.get(guid)!!.pieces.size)
        val version = FractureAssets.version(guid)
        FractureAssets.clock = System::currentTimeMillis
        FractureAssets.poll() // the engine polls with the real clock before a test clock takes over
        FractureAssets.clock = { now }

        val stamp = file.lastModified()
        file.writeText(FractureFormat.encode(FractureData(pieces = List(3) { piece("Cell_$it", 1f) })))
        file.setLastModified(stamp - 2000)
        now += 1000
        assertEquals(emptyList<String>(), FractureAssets.poll(), "not stable yet")
        now += 1000
        assertEquals(listOf(guid), FractureAssets.poll())

        assertEquals(version + 1, FractureAssets.version(guid))
        assertEquals(3, FractureAssets.get(guid)!!.pieces.size)
    }

    @Test
    fun Pack_ShipsTheFractureAndItsModel_AndTheGameLoadsIt() {
        val registry = AssetRegistry(projectDir)
        val (_, guid) = fracture(registry, pieces = 4)
        val modelId = AssetMeta.read(File(modelsDir, "crate.obj"))!!.guid.value
        val scene = Scene("Main").apply { addChild(GameObject("Crate").addComponent(DestructibleComponent(fracture = guid))) }
        val paths = AssetPaths().apply { projectRoot = projectDir.absoluteFile }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(Serializer(paths).encodeFile(FileKind.SCENE, scene)) }
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden")) // the game has only the pack

        val game = openPack(out)
        val table = PackedGuids.read(game)
        assertEquals("Assets/Models/crate/crate.${FractureData.EXTENSION}", table[guid])
        assertEquals("Assets/Models/crate/crate.obj", table[modelId], "the fractured model comes along")
        FractureAssets.source = FractureAssetSource.forPack(game)
        val data = FractureAssets.get(guid)!!
        assertEquals(4, data.pieces.size)
        assertEquals(modelId, data.model)
    }

    private fun openPack(out: File): AssetPaths {
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }
}
