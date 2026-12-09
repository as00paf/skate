package com.pafoid.skate.engine.assets.navigation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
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
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** AST-74: `.nav` and `.aiprofile` assets load by GUID in the editor and from a pack, and hot reload. */
class NavAssetsTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val editor by lazy { AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() } }
    private var now = 0L

    @BeforeEach
    fun setUp() {
        listOf(NavAssets, AiProfiles).forEach { it.clear(); it.pollIntervalMs = 0; it.clock = { now } }
    }

    @AfterEach
    fun tearDown() {
        listOf(NavAssets, AiProfiles).forEach { it.clear(); it.pollIntervalMs = 500; it.clock = System::currentTimeMillis }
    }

    private fun bakedNav(registry: AssetRegistry, grid: NavGrid = NavFormatTest.grid()): Pair<File, String> {
        val file = File(ProjectLayout.scenesDir(projectDir), "Main.${NavFormat.EXTENSION}")
        NavFormat.write(file, grid)
        return file to registry.register(file).value
    }

    @Test
    fun Editor_LoadsANavByGuid_Once_AndExplainsFailures() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = bakedNav(registry)
        assertEquals("navigation", AssetMeta.read(file)!!.importer)
        val grid = NavAssets.get(guid, editor)!!
        NavFormatTest.assertSameGrid(NavFormatTest.grid(), grid)
        assertSame(grid, NavAssets.get(guid, editor), "decoded once")
        assertNull(NavAssets.get("", editor))

        val broken = File(ProjectLayout.scenesDir(projectDir), "Broken.nav").apply { writeText("nope") }
        val brokenId = registry.register(broken).value
        assertNull(NavAssets.get(brokenId, editor))
        assertTrue("not a .nav" in NavAssets.failure(brokenId, editor)!!, NavAssets.failure(brokenId, editor))
    }

    @Test
    fun HotReload_ARebakeIsReadAgain_OnceStable() {
        val registry = AssetRegistry(projectDir)
        val (file, guid) = bakedNav(registry)
        NavAssets.get(guid, editor)
        val version = NavAssets.version(guid)

        val stamp = file.lastModified()
        val rebaked = NavFormatTest.grid().let { NavGrid(0f, 0f, 1f, 1, 1, 0.4f, intArrayOf(0, 1), floatArrayOf(5f), booleanArrayOf(true), 7L) }
        NavFormat.write(file, rebaked)
        file.setLastModified(stamp - 2000)
        now += 1000
        assertEquals(emptyList<String>(), NavAssets.poll(editor), "not stable yet")
        now += 1000
        assertEquals(listOf(guid), NavAssets.poll(editor))
        assertEquals(version + 1, NavAssets.version(guid))
        assertEquals(7L, NavAssets.get(guid, editor)!!.sourceHash)
    }

    @Test
    fun Export_ShipsTheScenesNavAndEveryProfile_AndTheGameLoadsThem() {
        val registry = AssetRegistry(projectDir)
        val (_, navId) = bakedNav(registry)
        val profileFile = File(ProjectLayout.assetsDir(projectDir), "Data/AI/shooter.${AiProfile.EXTENSION}")
            .apply { parentFile.mkdirs(); writeText(AiProfile(preferredRange = 12f, strafe = true).encode()) }
        val profileId = registry.register(profileFile).value
        assertEquals("aiprofile", AssetMeta.read(profileFile)!!.importer)
        val unused = File(ProjectLayout.scenesDir(projectDir), "Old.${NavFormat.EXTENSION}").also { NavFormat.write(it, NavFormatTest.grid()) }
        val unusedId = registry.register(unused).value

        val scene = Scene("Main").apply { addChild(GameObject("Navigation").addComponent(NavigationComponent(navData = navId))) }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene").apply { writeText(Serializer(editor).encodeFile(FileKind.SCENE, scene)) }
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
        val out = File(dir, "out")
        assertTrue(AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings")).pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden")) // the game has only the pack

        val game = openPack(out)
        assertEquals("Scenes/Main.${NavFormat.EXTENSION}", PackedGuids.read(game)[navId])
        NavFormatTest.assertSameGrid(NavFormatTest.grid(), NavAssets.get(navId, game)!!)
        assertEquals(AiProfile(preferredRange = 12f, strafe = true), AiProfiles.get(profileId, game))
        assertNull(PackedGuids.read(game)[unusedId], "a .nav no scene names stays out")
    }

    private fun openPack(out: File): AssetPaths {
        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
        return AssetPaths().apply { pack = resolver; engineDefaults = EngineDefaultResolver(File(dir, "no-engine")) }
    }
}
