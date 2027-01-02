package com.pafoid.skate.engine.animation.retarget

import com.pafoid.skate.engine.assets.cooked.CookedModels
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.loading.LoaderAssetCodec
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** In an exported game the jacket is remapped from the pack's cooked `.skmodel` files, with no Assimp, as in the editor. */
class JointRemapExportTest {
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

    private fun exportedGame(): AssetPaths {
        File(JAMES).copyTo(File(project, "Assets/Packed/body.glb"))
        File(JACKET).copyTo(File(project, "Assets/Packed/jacket.glb"))
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        val logged = mutableListOf<String>()
        val logger = mockk<LoggerService>(relaxed = true) {
            every { logEngine(any(), any()) } answers { logged += firstArg<String>() }
        }
        val packer = AssetsPacker(logger, File(dir, "no-strings"))
        assertTrue(packer.pack(Project(name = "Game", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList()), onlyReferenced = false))
        assertTrue(logged.none { it.startsWith("Could not cook") }, logged.filter { it.startsWith("Could not cook") }.toString())
        val bin = File(project, AssetsPacker.BUILDS_DIR + "/" + AssetsPacker.BIN_FILE).readBytes()
        project.deleteRecursively()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        return AssetPaths().apply { pack = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) } }
    }

    private fun joints(result: JointRemapResult): List<IntArray> {
        assertTrue(result is JointRemapResult.Remapped, "expected a remap, got $result")
        return (result as JointRemapResult.Remapped).joints
    }

    /** The VAO loader hands back the arrays it was given. */
    private fun editorJoints(): List<IntArray> {
        val vao = mockk<VAOLoader> {
            every { loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
                MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
            }
        }
        val loader = AssimpLoader(mockk(relaxed = true), vao)
        val jacket = loader.loadModel(JACKET)
        val body = loader.loadModel(JAMES).skeleton
        return joints(JointRemap.remap(jacket.mesh, jacket.skeleton.orFail(), body.orFail()))
    }

    @Test
    fun ExportedGame_RemapsTheJacketOntoJames_WithoutAssimp() {
        val paths = exportedGame()
        val codec = paths.codec()
        fun load(path: String) = codec.buildModel(codec.decodeModel(paths.localPath(path)), path)
        val james = load("Assets/Packed/body.glb")
        val jacket = load("Assets/Packed/jacket.glb")

        val game = joints(JointRemap.remap(jacket.mesh, jacket.skeleton.orFail(), james.skeleton.orFail()))
        val editor = editorJoints()
        assertEquals(editor.size, game.size)
        editor.indices.forEach { assertTrue(editor[it].contentEquals(game[it]), "part $it joints differ from the editor's") }

        val cooked = paths.cookedModels().read(paths.localPath("Assets/Packed/jacket.glb")).orFail()
        val cookedJacket = CookedModels.model(cooked, "Assets/Packed/jacket.glb")
        val fromData = joints(JointRemap.remap(cookedJacket, james.skeleton.orFail()))
        game.indices.forEach { assertTrue(game[it].contentEquals(fromData[it]), "part $it") }
    }

    @Test
    fun ModelDataNames_AreTheSkeletonsBoneNamesByIndex() {
        val paths = exportedGame()
        val cooked = paths.cookedModels().read(paths.localPath("Assets/Packed/jacket.glb")).orFail()
        val names = JointRemap.names(CookedModels.model(cooked, "jacket"))
        val codec = paths.codec()
        val jacket = codec.buildModel(codec.decodeModel(paths.localPath("Assets/Packed/jacket.glb")), "jacket")
        assertEquals(JointRemap.names(jacket.skeleton.orFail()), names)
    }

    private fun AssetPaths.cookedModels() = CachedModelReader(cacheFor = { null }, packed = ::packedModel)

    private fun AssetPaths.codec() = LoaderAssetCodec(
        TextureLoader(), mockk<AssimpLoader>(), mockk<AnimationLoader>(),
        ModelBuilder(TextureLoader(), VAOLoader()), cookedModels(),
    )

    private companion object {
        const val JAMES = "assets/Models/james.glb"
        const val JACKET = "assets/Models/skate_jacket.glb"
    }
}
