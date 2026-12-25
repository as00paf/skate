package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Sprite
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executors

class SceneAssetPrefetchTest {
    @TempDir
    lateinit var project: File

    private val paths by lazy { AssetPaths().apply { projectRoot = project } }

    private fun file(rel: String) = File(project, rel).apply { parentFile.mkdirs(); writeText("x") }

    private fun manager(codec: AssetCodec) = AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true), codec)

    /** Shaped like a new project's scene: sky, a textured skinned character with clips, a .skmat prop, a sprite. */
    private fun newProjectScene(): Scene {
        listOf("Assets/Textures/sky_hdri.png", "Assets/Models/james.glb", "Assets/Textures/james.png", "Assets/Models/rail.obj",
            "Assets/Textures/metal.png", "Assets/Textures/ui.png", "Assets/Animations/idle.fbx").forEach(::file)
        File(project, "Assets/Materials/rail.skmat").apply {
            parentFile.mkdirs()
            writeText(MaterialAsset.from(Material(baseColorTexture = Texture(filePath = "Assets/Textures/metal.png"))).toJson())
        }
        val scene = Scene("Main")
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = "Assets/Textures/sky_hdri.png")))
        val james = GameObject("James")
            .addComponent(RenderComponent(model = `3dModel`(path = "Assets/Models/james.glb"),
                material = Material(baseColorTexture = Texture(filePath = "Assets/Textures/james.png"))))
            .addComponent(Animator().apply { animations += Animation("idle", emptyList(), 1f, "Assets/Animations/idle.fbx") })
        val rail = GameObject("Rail").addComponent(RenderComponent(model = `3dModel`(path = "Assets/Models/rail.obj"),
            materialPath = "Assets/Materials/rail.skmat"))
        james.addChild(rail)
        val sprite = GameObject("Logo").addComponent(SpriteRenderer(sprite = Sprite(texture = Texture(filePath = "Assets/Textures/ui.png"))))
        scene.addChild(james)
        scene.addChild(sprite)
        return scene
    }

    private fun sceneManager(assets: AssetsManager) =
        SceneManager(assets, EventSystem(), Serializer(paths), mockk(relaxed = true), mockk(relaxed = true))

    private fun onWorker(block: () -> Unit) {
        val worker = Executors.newSingleThreadExecutor { Thread(it, "decode-worker") }
        try { worker.submit(block).get() } finally { worker.shutdown() }
    }

    private fun readText(path: String) = File(paths.absolute(path)).takeIf { it.isFile }?.readText()

    @Test
    fun OpeningPrefetchedScene_DecodesNothingOnTheMainThread() {
        val codec = FakeAssetCodec()
        val assets = manager(codec)
        val scene = newProjectScene()

        onWorker { assets.prefetch(SceneAssetCollector.collect(listOf(scene), ::readText)) }
        sceneManager(assets).resolveSceneReferences(scene)

        val main = Thread.currentThread().name
        assertEquals(setOf("decode-worker"), codec.decodeThreads(), "decodes: ${codec.calls}")
        assertEquals(4, codec.ops("uploadTexture").size) // sky, james.png, metal.png (from the .skmat), ui.png
        assertEquals(2, codec.ops("buildModel").size)
        assertTrue(codec.calls.filter { !it.first.startsWith("decode") }.all { it.second == main })
        val render = scene.children.first().requireComponent<RenderComponent>()
        assertEquals(File(project, "Assets/Models/james.glb").absolutePath, render.model.orFail().path)
        assertEquals(1, scene.children.first().requireComponent<Animator>().animations.size)
        assertEquals(0, assets.prefetchedCount)
    }

    @Test
    fun OpeningSceneWithoutPrefetch_DecodesOnTheCallingThread() {
        val codec = FakeAssetCodec()
        sceneManager(manager(codec)).resolveSceneReferences(newProjectScene())
        assertEquals(setOf(Thread.currentThread().name), codec.decodeThreads())
    }

    @Test
    fun Collector_ListsSkyModelsMaterialTexturesSpritesAndClips() {
        val refs = SceneAssetCollector.collect(listOf(newProjectScene()), ::readText)
        assertEquals(setOf("Assets/Textures/sky_hdri.png", "Assets/Textures/james.png", "Assets/Textures/metal.png", "Assets/Textures/ui.png"), refs.textures)
        assertEquals(setOf("Assets/Models/james.glb", "Assets/Models/rail.obj"), refs.models)
        assertEquals(setOf("Assets/Animations/idle.fbx"), refs.animations)
    }

    @Test
    fun UploadPrefetched_UploadsInBatchesAndReportsWhatIsLeft() {
        val codec = FakeAssetCodec()
        val assets = manager(codec)
        listOf("a.png", "b.png", "c.png").forEach { file("Assets/$it") }
        onWorker { assets.prefetch(SceneAssetRefs(textures = setOf("Assets/a.png", "Assets/b.png", "Assets/c.png"))) }

        assertEquals(1, assets.uploadPrefetched(2))
        assertEquals(0, assets.uploadPrefetched(2))
        assertEquals(3, codec.ops("uploadTexture").size)
        assertTrue(assets.hasTexture(File(project, "Assets/a.png").absolutePath))
    }

    @Test
    fun Prefetch_SkipsCachedAssetsAndDiscardFreesThePending() {
        val codec = FakeAssetCodec()
        val assets = manager(codec)
        file("Assets/a.png"); file("Assets/m.obj")
        assets.getTexture("Assets/a.png")
        codec.calls.clear()

        var progress = 0 to 0
        onWorker { assets.prefetch(SceneAssetRefs(textures = setOf("Assets/a.png"), models = setOf("Assets/m.obj"))) { d, t -> progress = d to t } }
        assertEquals(1 to 1, progress)
        assertEquals(listOf("decodeModel ${File(project, "Assets/m.obj").absolutePath}"), codec.calls.map { it.first })

        assets.discardPrefetched()
        assertEquals(1, codec.ops("discardModel").size)
        assertEquals(0, assets.prefetchedCount)
    }

    @Test
    fun FailedPrefetch_IsReportedOnMainWithoutDecodingAgain() {
        val codec = FakeAssetCodec(fail = setOf("broken.png"))
        val assets = manager(codec)
        file("Assets/broken.png")
        onWorker { assets.prefetch(SceneAssetRefs(textures = setOf("Assets/broken.png"))) }

        RhiContext.device = FakeRhiDevice()
        try {
            val texture = assets.getTexture("Assets/broken.png")
            val default = assets.getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE)
            assertSame(default.rhi, texture.rhi, "the failure falls back to the default texture")
        } finally {
            RhiContext.device = null
        }
        assertEquals(1, codec.ops("decodeTexture").size)
        assertEquals(setOf("decode-worker"), codec.decodeThreads())
    }

    @Test
    fun Prefetch_ResolvesWithTheGivenPaths_BeforeTheProjectIsOpen() {
        val codec = FakeAssetCodec()
        val assets = AssetsManager(Serializer(AssetPaths()), mockk<LoggerService>(relaxed = true), codec)
        file("Assets/a.png")
        onWorker { assets.prefetch(SceneAssetRefs(textures = setOf("Assets/a.png")), resolver = paths) }

        assets.paths.projectRoot = project // the project opens on the main thread
        val texture = assets.getTexture("Assets/a.png")

        assertSame(texture, assets.getTextures().single())
        assertEquals(setOf("decode-worker"), codec.decodeThreads())
    }
}
