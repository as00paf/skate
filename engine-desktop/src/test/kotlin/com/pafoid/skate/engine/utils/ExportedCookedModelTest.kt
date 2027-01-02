package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import com.pafoid.skate.engine.assets.loaders.GltfFixture
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.loading.LoaderAssetCodec
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class ExportedCookedModelTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private var previous: RhiDevice? = null

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
    }

    @AfterEach
    fun restoreDevice() {
        RhiContext.device = previous
    }

    private class Exported(val atlas: Atlas, val bin: ByteArray, val header: Int, val entries: List<String>)

    private fun export(): Exported {
        File("assets/Models/Foliage/tree_pine_lod0.glb").copyTo(File(project, "Assets/Models/tree.glb"))
        File("assets/Animations/jump.fbx").copyTo(File(project, "Assets/Animations/cooked_hop.fbx"))
        File("assets/Animations/Parkour/QuaterniusCrouch.glb").copyTo(File(project, "Assets/Animations/two_clips.glb"))
        GltfFixture.write(File(project, "Assets/Models/table"), "table", "textures/table_diff_1k.png")
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"))
        assertTrue(packer.pack(Project(name = "Game", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList()), onlyReferenced = false))
        val builds = File(project, AssetsPacker.BUILDS_DIR)
        val bin = File(builds, AssetsPacker.BIN_FILE).readBytes()
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        project.deleteRecursively()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        return Exported(atlas, bin, header, manifest.entries.map { it.path })
    }

    private fun gamePaths(e: Exported) =
        AssetPaths().apply { pack = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(e.atlas, e.bin, e.header) } }

    private fun AssetPaths.cookedModels() = CachedModelReader(cacheFor = { null }, packed = ::packedModel)

    private fun AssetPaths.codec() = LoaderAssetCodec(
        TextureLoader(), mockk<AssimpLoader>(), mockk<AnimationLoader>(),
        ModelBuilder(TextureLoader(), VAOLoader()), cookedModels(),
    )

    @Test
    fun Export_PacksACookedCompanionPerModelAndAnimation() {
        val packed = export().entries
        listOf("Assets/Models/tree.glb", "Assets/Animations/cooked_hop.fbx", "Assets/Models/table/table.gltf").forEach {
            assertTrue("$it.skmodel" in packed, "$it.skmodel missing from $packed")
        }
    }

    @Test
    fun ExportedGame_LoadsModelsAndClipsThroughTheCodec_WithoutAssimp() {
        val paths = gamePaths(export())
        val codec = paths.codec()

        val tree = codec.buildModel(codec.decodeModel(paths.localPath("Assets/Models/tree.glb")), "Assets/Models/tree.glb")
        val source = AssimpLoader(TextureLoader(), VAOLoader()).loadModel("assets/Models/Foliage/tree_pine_lod0.glb")
        assertEquals(source.mesh, tree.mesh)

        val table = codec.buildModel(codec.decodeModel(paths.localPath("Assets/Models/table/table.gltf")), "Assets/Models/table/table.gltf")
        assertEquals(GltfFixture.TEXTURE_SIZE, table.mesh.single().material.baseColorTexture?.width, "texture beside the model")

        val clip = codec.decodeAnimations(paths.localPath("Assets/Animations/cooked_hop.fbx")).single()
        val sourceClip = AnimationLoader().loadAnimations("assets/Animations/jump.fbx").first()
        assertEquals(sourceClip.channels.size, clip.channels.size)
        assertEquals(sourceClip.duration, clip.duration)
    }

    @Test
    fun ExportedGame_LeavesACookedModelInThePack_UntilItsSourceIsAskedFor() {
        val paths = gamePaths(export())
        val local = paths.localPath("Assets/Models/tree.glb")
        assertFalse(File(local).exists())
        assertTrue(paths.isThere(local))

        assertEquals(local, paths.sourcePath(local))
        assertArrayEquals(File("assets/Models/Foliage/tree_pine_lod0.glb").readBytes(), File(local).readBytes())
        assertNotNull(paths.cookedModels().read(local), "the cooked version is still read")
    }

    @Test
    fun ExportedGame_FindsALoadedCookedModel_LeftInThePack() {
        val exported = export()
        val assets = AssetsManager(Serializer(gamePaths(exported)), mockk<LoggerService>(relaxed = true))
        assets.assetsResolver.initialize(exported.atlas, exported.bin, exported.header)
        val path = "Assets/Models/tree.glb"
        assertNull(assets.loadedModel(path))

        val model = assets.loadModel(path)

        assertSame(model, assets.loadedModel(path))
        assertFalse(File(model.path).exists(), "still in the pack")
    }

    @Test
    fun ExportedGame_LoadsEachClipOfAPackedFileByItsName() {
        val exported = export()
        val assets = AssetsManager(Serializer(gamePaths(exported)), mockk<LoggerService>(relaxed = true))
        assets.assetsResolver.initialize(exported.atlas, exported.bin, exported.header)

        listOf("Crouch_Fwd_Loop", "Crouch_Idle_Loop").forEach { name ->
            assertEquals(name, assets.loadAnimationSync("Assets/Animations/two_clips.glb", name).name)
        }
    }
}
