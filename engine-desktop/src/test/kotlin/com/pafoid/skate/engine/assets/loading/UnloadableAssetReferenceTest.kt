package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Sprite
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.DecodedModel
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.File

private const val DAMAGED = "damaged"
private const val MODEL = "Assets/Models/crate.obj"
private const val PREFAB_MODEL = "Assets/Models/lamp.obj"
private const val COLOR = "Assets/Textures/color.png"
private const val METAL = "Assets/Textures/metal.png"
private const val SKY = "Assets/Textures/sky.png"
private const val LOGO = "Assets/Textures/logo.png"
private const val MATERIAL = "Assets/Materials/metal.skmat"
private const val WALK = "Assets/Animations/walk.fbx"
private const val RUN = "Assets/Animations/run.fbx"
private const val SOUND = "Assets/Sounds/hit.wav"
private const val BROKEN = "Assets/Prefabs/broken.prefab"
private const val LAMP = "Assets/Prefabs/lamp.prefab"
private val FILES = listOf(MODEL, PREFAB_MODEL, COLOR, METAL, SKY, LOGO, MATERIAL, WALK, RUN, SOUND, BROKEN, LAMP)

class UnloadableAssetReferenceTest {
    @TempDir
    lateinit var project: File

    private var previous: RhiDevice? = null
    private val sceneFile get() = File(project, "Assets/Scenes/Main.scene")

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
    }

    @AfterEach
    fun restoreDevice() {
        RhiContext.device = previous
    }

    private class ContentCodec(private val fake: FakeAssetCodec = FakeAssetCodec()) : AssetCodec by fake {
        private fun check(path: String) {
            val file = File(path)
            check(file.isFile && file.readText() != DAMAGED) { "cannot read $path" }
        }

        override fun decodeTexture(path: String) = check(path).let { fake.decodeTexture(path) }
        override fun decodeModel(path: String): DecodedModel = check(path).let { fake.decodeModel(path) }
        override fun decodeAnimation(path: String): Animation = check(path).let {
            Animation(File(path).nameWithoutExtension, emptyList(), 1f, path)
        }
    }

    private inner class Session(headless: Boolean) {
        val serializer = Serializer(AssetPaths().apply { projectRoot = project })
        private val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
        val assets = AssetsManager(serializer, logger, ContentCodec(), referenceOnly = headless)
        val scenes = SceneManager(assets, EventSystem(logger), serializer, mockk(relaxed = true), logger)

        fun load(): Scene = serializer.decodeFile<Scene>(FileKind.SCENE, sceneFile.readText()).also {
            it.sourceFile = sceneFile
            scenes.openScene(it, forceSingle = true)
        }

        fun save(scene: Scene) = scenes.saveSceneAs(scene, sceneFile)
    }

    private fun write(path: String, text: String = "original") =
        File(project, path).apply { parentFile.mkdirs() }.also { file ->
            file.writeText(text)
            AssetMeta.readOrCreate(file)
        }

    private fun createProject(headless: Boolean) {
        FILES.forEach(::write)
        listOf(MODEL, PREFAB_MODEL).forEach { write(it, File("assets/Models/cube.obj").readText()) }
        val setup = Session(headless)
        val paths = setup.serializer.assetPaths
        fun path(asset: String) = File(project, asset).path
        val metal = Material(baseColorTexture = Texture(filePath = path(METAL)))
        write(MATERIAL, MaterialAsset.from(metal, paths = paths).toJson())
        val prefabs = PrefabService(setup.serializer)
        val lamp = GameObject("Lamp").addComponent(RenderComponent(model = `3dModel`(path(PREFAB_MODEL))))
        val lampPrefab = prefabs.createAsset("1".repeat(32), lamp)
        val store = PrefabStore(setup.serializer)
        store.save(lampPrefab, File(project, LAMP))
        store.save(prefabs.createAsset("2".repeat(32), GameObject("Broken")), File(project, BROKEN))

        val scene = Scene("Main")
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = path(SKY))))
        val inline = Material(baseColorTexture = Texture(filePath = path(COLOR)))
        val clips = listOf(WALK, RUN).map { Animation(File(it).nameWithoutExtension, path = path(it)) }
        val animator = Animator(animations = clips.toMutableList(), isPlaying = true)
        animator.controllerPath = "Assets/none.controller.json"
        scene.addChild(
            GameObject("Crate")
                .addComponent(RenderComponent(model = `3dModel`(path(MODEL)), material = inline))
                .addComponent(animator)
                .addComponent(AudioComponent(soundFilePath = path(SOUND)))
                .addComponent(DestructibleComponent().apply { brokenPrefab = path(BROKEN) }),
        )
        scene.addChild(
            GameObject("Rail")
                .addComponent(RenderComponent(model = `3dModel`(path(MODEL)), materialPath = path(MATERIAL))),
        )
        scene.addChild(GameObject("Logo").addComponent(SpriteRenderer(sprite = Sprite(Texture(filePath = path(LOGO))))))
        scene.addChild(prefabs.instantiate(store.load(File(project, LAMP))))
        scene.addChild(GameObject("Moved"))
        sceneFile.parentFile.mkdirs()
        setup.save(scene)
        Session(headless).run { save(load()) }
    }

    private fun content(scene: String): String =
        scene.lines().filter { "templateHash" !in it }.map { it.removeSuffix(",") }.sorted().joinToString("\n")

    private fun lose(asset: String, damaged: Boolean) =
        File(project, asset).run { if (damaged) writeText(DAMAGED) else check(delete()) }

    private fun assertLoaded(scene: Scene, asset: String) {
        val file = File(project, asset).absoluteFile
        fun render(name: String) = scene.children.first { it.name == name }.requireComponent<RenderComponent>()
        fun sprite(name: String) = scene.children.first { it.name == name }.requireComponent<SpriteRenderer>().sprite
        val loaded = when (asset) {
            MODEL -> render("Crate").model?.path
            PREFAB_MODEL -> render("Lamp").model?.path
            COLOR -> render("Crate").material?.baseColorTexture?.filePath
            METAL -> render("Rail").material?.baseColorTexture?.filePath
            SKY -> scene.requireComponent<EnvironmentComponent>().skyTexture?.filePath
            LOGO -> sprite("Logo").texture?.filePath
            else -> null
        }
        if (loaded != null) assertEquals(file, File(loaded).absoluteFile)
    }

    @ParameterizedTest
    @CsvSource("false,false", "false,true", "true,false", "true,true")
    fun Scene_KeepsTheReferencesOfUnloadableFiles(headless: Boolean, damaged: Boolean) {
        createProject(headless)
        val original = sceneFile.readText()
        val contents = FILES.associateWith { File(project, it).readBytes() }

        FILES.forEach { asset ->
            lose(asset, damaged)
            val session = Session(headless)
            val scene = session.load()
            scene.children.first { it.name == "Moved" }.tag = asset
            session.save(scene)
            val saved = sceneFile.readText()
            assertTrue(asset in saved, "the other object's change is saved")
            assertEquals(content(original), content(saved.replace(asset, "")), "$asset: references")

            File(project, asset).writeBytes(contents.getValue(asset))
            assertLoaded(session.load(), asset)
            assertLoaded(Session(headless).load(), asset)
            sceneFile.writeText(original)
        }
    }

    @Test
    fun Clips_AreKeptInTheirOrder_WhenOneCannotBeLoaded() {
        createProject(headless = false)
        lose(WALK, damaged = false)
        val session = Session(headless = false)
        val animator = session.load().children.first { it.name == "Crate" }.requireComponent<Animator>()
        assertEquals(listOf("run"), animator.animations.map { it.name })

        File(project, WALK).writeText("original")
        session.assets.paths.retryUnknownReferences()
        animator.resolveAnimationsFromPaths(session.assets, LoggerService())
        assertEquals(listOf("walk", "run"), animator.animations.map { it.name })
    }

    @Test
    fun MaterialFile_KeepsTheTextureItCannotLoad() {
        createProject(headless = false)
        val saved = MaterialAsset.load(File(project, MATERIAL)).textures
        lose(METAL, damaged = false)
        val session = Session(headless = false)
        val rail = session.load().children.first { it.name == "Rail" }.requireComponent<RenderComponent>()
        assertEquals(saved, MaterialAsset.from(rail.material.orFail(), paths = session.serializer.assetPaths).textures)
    }

    @Test
    fun RepairedTexture_ReplacesItsPlaceholder_AndLeavesTheDefaultTexture() {
        val serializer = Serializer(AssetPaths().apply { projectRoot = project })
        val assets = AssetsManager(serializer, LoggerService().also { it.consoleSink = { _, _ -> } })
        val file = write(SKY, DAMAGED).absoluteFile
        val placeholder = assets.getTexture(file.path)
        val default = assets.getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE)
        val defaultImage = default.rhi as FakeRhiDevice.Texture
        assertSame(defaultImage, placeholder.rhi)

        File("assets/Textures/white.png").copyTo(file, overwrite = true)
        assertTrue(assets.reimportTexture(file))

        assertNotSame(defaultImage, placeholder.rhi)
        assertSame(placeholder, assets.getTexture(file.path))
        assertSame(defaultImage, default.rhi)
        assertFalse(defaultImage.closed)
    }
}
