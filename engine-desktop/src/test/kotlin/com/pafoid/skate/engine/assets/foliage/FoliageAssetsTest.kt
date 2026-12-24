package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.vegetation.FoliageKind
import com.pafoid.skate.engine.render.vegetation.FoliageLod
import com.pafoid.skate.engine.render.vegetation.FoliageType
import com.pafoid.skate.engine.render.vegetation.FoliageWindProfile
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class FoliageAssetsTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val assets get() = ProjectLayout.assetsDir(projectDir)
    private val engine = EngineDefaultResolver()
    private val editor by lazy { AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = engine } }
    private var now = 0L
    private val baked = mutableListOf<FoliageType>()

    @BeforeEach
    fun setUp() {
        FoliageAssets.clear()
        FoliageAssets.pollIntervalMs = 0
        FoliageAssets.clock = { now }
    }

    @AfterEach
    fun tearDown() {
        FoliageAssets.clear()
        FoliageAssets.pollIntervalMs = 500
        FoliageAssets.clock = System::currentTimeMillis
        FoliageImpostors.baker = null
    }

    /** A project tree model and a `.skfoliage` naming it by GUID; returns the foliage file and its GUID. */
    private fun projectTree(registry: AssetRegistry, lods: Int = 1): Pair<File, String> {
        val model = File(assets, "Models/Trees/oak.obj").apply { parentFile.mkdirs(); writeText("v 0 0 0\nv 1 0 0\nv 0 3 0\nf 1 2 3\n") }
        val modelId = registry.register(model).value
        val type = FoliageType(kind = FoliageKind.MESH, lods = List(lods) { FoliageLod(modelId, 0.1f / (it + 1)) })
        val file = File(assets, "Data/Foliage/oak.${FoliageType.EXTENSION}").apply { parentFile.mkdirs(); writeText(type.toJson()) }
        return file to registry.register(file).value
    }

    private fun fakeBaker() {
        FoliageImpostors.baker = FoliageImpostorBaker { type, out -> baked += type; out.writeText("atlas"); true }
    }

    @Test
    fun EngineTypes_LoadWithTheirBundledModels() {
        for (ref in EngineDefaults.Foliage.TYPES) {
            val type = FoliageAssets.get(ref, editor)
            assertNotNull(type, "$ref: ${FoliageAssets.failure(ref, editor)}")
            assertEquals(FoliageKind.MESH, type.orFail().kind)
            assertEquals(FoliageWindProfile.TREE, type.wind.profile)
            type.effectiveLods().forEach { assertTrue(it.model in EngineDefaults.Foliage.MODELS, it.model) }
        }
        assertEquals(2, FoliageAssets.get(EngineDefaults.Foliage.TREE_ROUND, editor).orFail().effectiveLods().size)
        assertTrue(EngineDefaults.Foliage.ALL.all { it in EngineDefaults.CATALOG })
    }

    @Test
    fun ProjectType_LoadsByGuid_WithItsModelGuidAsAPath() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = projectTree(registry)

        assertEquals("foliage", AssetMeta.read(file).orFail().importer)
        val type = FoliageAssets.get(guid, editor).orFail()
        assertEquals("Assets/Models/Trees/oak.obj", type.lods.single().model)
        assertTrue(type === FoliageAssets.get(guid, editor), "decoded once")
        assertEquals(type, FoliageAssets.get("Assets/Data/Foliage/oak.${FoliageType.EXTENSION}", editor), "by path too")
        assertNull(FoliageAssets.get("0b9d2d1c5e1f4e3a9c7b000000000000", editor))
        assertNotNull(FoliageAssets.failure("0b9d2d1c5e1f4e3a9c7b000000000000", editor))

        file.writeText("""{ "version": ${FoliageType.CURRENT_VERSION + 1} }""")
        FoliageAssets.invalidate(guid)
        assertTrue(FoliageAssets.failure(guid, editor).orFail().contains("newer"), FoliageAssets.failure(guid, editor))
    }

    @Test
    fun HotReload_RereadsAChangedType_AndRebakesItsImpostor() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = projectTree(registry, lods = 1)
        fakeBaker()
        assertEquals(1, FoliageAssets.get(guid, editor).orFail().lods.size)
        val version = FoliageAssets.version(guid)
        assertEquals(1, baked.size, "baked on first use")

        val type = FoliageType.fromJson(file.readText())
        val stamp = file.lastModified()
        file.writeText(type.copy(lods = type.lods + type.lods, tintVariation = 0.4f).toJson())
        file.setLastModified(stamp - 2000)
        now += 1000
        assertEquals(emptyList<String>(), FoliageAssets.poll(editor), "not stable yet")
        now += 1000
        assertEquals(listOf(guid), FoliageAssets.poll(editor))

        assertEquals(version + 1, FoliageAssets.version(guid))
        assertEquals(2, FoliageAssets.get(guid, editor).orFail().lods.size)
        assertEquals(2, baked.size, "rebaked after the change")
        assertEquals("Assets/Models/Trees/oak.obj", baked.last().lods.first().model, "the baker gets paths")
    }

    @Test
    fun HotReload_ABrokenTypeLoadsOnceFixed() {
        val (file, guid) = projectTree(AssetRegistry(projectDir))
        val valid = file.readText()
        file.writeText("{")
        assertNull(FoliageAssets.get(guid, editor))
        assertNotNull(FoliageAssets.failure(guid, editor))

        file.writeText(valid)
        now += 1000
        FoliageAssets.poll(editor)
        now += 1000
        assertEquals(listOf(guid), FoliageAssets.poll(editor))
        assertNull(FoliageAssets.failure(guid, editor))
        assertNotNull(FoliageAssets.get(guid, editor))
    }

    @Test
    fun ImpostorHook_BakesOncePerChange_AndTheTypePointsAtTheAtlas() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = projectTree(registry)
        val grass = File(assets, "Data/Foliage/grass.${FoliageType.EXTENSION}").apply { writeText(FoliageType().toJson()) }
        fakeBaker()

        val type = FoliageAssets.get(guid, editor).orFail()
        assertEquals("Assets/Data/Foliage/oak.${FoliageType.EXTENSION}${FoliageImpostors.SUFFIX}", type.impostor)
        assertTrue(FoliageImpostors.cacheFile(file).isFile)
        assertFalse(FoliageImpostors.bake(file, FoliageType.fromJson(file.readText())), "fresh atlas: no bake")
        assertTrue(FoliageImpostors.bake(file, FoliageType.fromJson(file.readText()), force = true))
        FoliageAssets.get(registry.register(grass).value, editor)
        assertFalse(FoliageImpostors.cacheFile(grass).exists(), "grass has no impostor")
        assertEquals(2, baked.size)

        FoliageImpostors.baker = FoliageImpostorBaker { _, _ -> error("no GL") }
        assertFalse(FoliageImpostors.bake(file, FoliageType.fromJson(file.readText()), force = true))
        assertEquals("atlas", FoliageImpostors.cacheFile(file).readText(), "a failed bake keeps the old atlas")
    }

    @Test
    fun Masks_RoundTripAsGreyPng_AndSampleBilinearly() {
        val mask = DensityMask(4, 2)
        for (x in 0 until 4) { mask[x, 0] = 0f; mask[x, 1] = x / 3f }
        val path = FoliageMasks.maskPath("Scenes/Main.scene", "ent-1", 2)
        assertEquals("Scenes/Main.scene.foliage/ent-1/2.png", path)
        FoliageMasks.write(File(projectDir, path), mask)

        val read = FoliageMasks.read(editor, path).orFail()
        assertEquals(4, read.width)
        assertEquals(mask.values.toList(), read.values.toList())
        assertEquals(0f, read.sample(0f, 0f))
        assertEquals(1f, read.sample(1f, 1f), 1e-3f)
        assertEquals(0.5f, read.sample(1f, 0.5f), 1e-3f)
        assertNull(FoliageMasks.read(editor, "Scenes/Missing.scene.foliage/x/0.png"))
        assertEquals(1f, DensityMask(2, 2).sample(0.3f, 0.7f), "a new mask is full density")
    }

    @Test
    fun Pack_ShipsTheTypeItsModelsAtlasAndMasks_AndTheGameLoadsThem() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = projectTree(registry)
        fakeBaker()
        FoliageAssets.get(guid, editor) // the editor bakes the atlas on first use
        val patch = GameObject("Trees").addComponent(FoliageComponent(layers = mutableListOf(FoliageLayer(guid), FoliageLayer(EngineDefaults.Foliage.BUSH))))
        val scene = Scene("Main").apply { addChild(patch) }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(Serializer(editor).encodeFile(FileKind.SCENE, scene)) }
        val maskPath = FoliageMasks.maskPath("Scenes/Main.scene", patch.guid, 0)
        FoliageMasks.write(File(projectDir, maskPath), DensityMask(2, 2).also { it[0, 0] = 0f })
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden")) // the game has only the pack
        FoliageImpostors.baker = null

        val game = openPack(out)
        assertEquals("Assets/Data/Foliage/oak.${FoliageType.EXTENSION}", PackedGuids.read(game)[guid])
        val type = FoliageAssets.get(guid, game).orFail()
        assertEquals("Assets/Models/Trees/oak.obj", type.lods.single().model)
        assertNotNull(game.readBytes(type.lods.single().model), "the LOD model is packed")
        assertEquals("atlas", game.readText(type.impostor), "the baked atlas is packed and used")
        assertEquals(0f, FoliageMasks.read(game, maskPath).orFail()[0, 0], "the scene's masks are packed")
        val bush = FoliageAssets.get(EngineDefaults.Foliage.BUSH, game).orFail()
        assertNotNull(game.readBytes(bush.lods.single().model), "an engine type brings its model")
        assertEquals(file.name, File(PackedGuids.read(game)[guid].orFail()).name)
    }

    @Test
    fun BuiltInGrass_IsAnEngineBuiltIn_WithNoFileToPack() {
        val scene = Scene("Main").apply { addChild(GameObject("Grass").addComponent(FoliageComponent())) }
        assertTrue(FoliageType.DEFAULT_GRASS_ID in Serializer(editor).encodeFile(FileKind.SCENE, scene), "a default patch names the grass")
        assertTrue(EngineDefaults.isBuiltIn(FoliageType.DEFAULT_GRASS_ID))
        assertFalse(FoliageType.DEFAULT_GRASS_ID in EngineDefaults.CATALOG)
    }

    private fun openPack(out: File): AssetPaths {
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }
}
