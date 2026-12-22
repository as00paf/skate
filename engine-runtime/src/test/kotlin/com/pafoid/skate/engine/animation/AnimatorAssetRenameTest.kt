package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.Atlas
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/** Scenes and prefabs save an Animator's controller and `.skanim` clips by GUID, so renaming them breaks nothing. */
class AnimatorAssetRenameTest {
    @TempDir
    lateinit var dir: File

    private val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
    private val project by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val paths by lazy { AssetPaths().apply { projectRoot = project.absoluteFile } }
    private val sceneFile by lazy { File(ProjectLayout.scenesDir(project), "Main.scene") }
    private val skeleton = Skeleton(Bone(0, "root", Matrix4f()), 1)

    private fun asset(name: String, text: String): File =
        File(ProjectLayout.assetsDir(project), "Animations/$name").apply {
            parentFile.mkdirs()
            writeText(text)
        }

    private val clip by lazy { asset("wave.skanim", SkAnimFormat.encode(SkClip(name = "wave", duration = 2f))) }
    private val controller by lazy {
        val graph = AnimationControllerAsset("greeter", "Greet", listOf(StateDef("Greet", "wave")))
        asset("greeter.controller.json", graph.toJson())
    }

    private fun hero() = GameObject("Hero").addComponent(
        Animator(mutableListOf(Animation("wave", duration = 2f, path = clip.absolutePath)))
            .apply { controllerPath = controller.absolutePath },
    )

    private fun save(scene: Scene) = sceneFile.writeText(Serializer(paths).encodeFile(FileKind.SCENE, scene))

    private fun saveHero() = save(Scene("Main").apply { addChild(hero()) })

    private fun load(): Scene = Serializer(paths).decodeFile(FileKind.SCENE, sceneFile.readText())

    private fun Scene.animator(): Animator = children.single().animator()

    private fun GameObject.animator(): Animator = checkNotNull(getComponent<Animator>()) { "$name has no Animator" }

    private fun guid(file: File): String =
        checkNotNull(AssetMeta.read(file)) { "no sidecar for ${file.name}" }.guid.value

    private fun rename(file: File, name: String): File = File(file.parentFile, name).also {
        assertTrue(AssetRegistry(project).apply { scan() }.move(file, it), "rename ${file.name}")
    }

    private fun File.normalized(): String = absoluteFile.normalize().path

    private fun assertPlays(animator: Animator, assets: AssetsManager) {
        animator.resolveAnimationsFromPaths(assets, logger)
        assertEquals(listOf("wave"), animator.animations.map { it.name }, "the clip loads")
        assertEquals(2f, animator.animations.single().duration)
        assertTrue(animator.resolveController(logger, skeleton, assets::readText), "the controller loads")
        assertEquals("Greet", animator.stateMachine?.currentState)
    }

    @Test
    fun SavedScene_StoresTheControllerAndClipGuids_EngineAssetsStayReferences() {
        val engineClip = "engine:Animations/Showcase/ShowcaseWarp.skanim"
        val stock = Animator(mutableListOf(Animation("warp", duration = 1f, path = engineClip)))
            .apply { controllerPath = HUMANOID_CONTROLLER }
        save(Scene("Main").apply {
            addChild(hero())
            addChild(GameObject("Stock").addComponent(stock))
        })
        val text = sceneFile.readText()

        listOf(clip, controller).forEach { file ->
            assertTrue(text.contains("\"${guid(file)}\""), "${file.name} is saved as its GUID")
            assertFalse(text.contains(file.name), "no path to ${file.name} is saved")
        }
        assertTrue(text.contains("\"$engineClip\"") && text.contains("\"$HUMANOID_CONTROLLER\""), text)
    }

    @Test
    fun RenamedController_ReopenedScene_StillRunsIt() {
        saveHero()
        val renamed = rename(controller, "welcome.controller.json")

        val animator = load().animator()

        assertEquals(renamed.normalized(), animator.controllerPath?.let { File(it).normalized() })
        assertPlays(animator, AssetsManager(Serializer(paths), logger))
    }

    @Test
    fun RenamedClip_ReopenedScene_StillPlaysIt() {
        saveHero()
        val renamed = rename(clip, "hello.skanim")

        val animator = load().animator()

        assertEquals(renamed.normalized(), File(animator.animations.single().path).normalized())
        assertPlays(animator, AssetsManager(Serializer(paths), logger))
    }

    @Test
    fun RenamedWhileTheSceneIsOpen_SaveAndReopen_KeepsBoth() {
        saveHero()
        val open = load()
        val renamedClip = rename(clip, "hello.skanim")
        val renamedController = rename(controller, "welcome.controller.json")

        save(open)

        val animator = load().animator()
        assertEquals(renamedClip.normalized(), File(animator.animations.single().path).normalized())
        assertEquals(renamedController.normalized(), animator.controllerPath?.let { File(it).normalized() })
    }

    @Test
    fun RenamedControllerAndClip_Prefab_InstantiatesWithTheNewPaths() {
        val serializer = Serializer(paths)
        val service = PrefabService(serializer)
        val file = File(ProjectLayout.assetsDir(project), "Prefabs/hero.prefab")
        PrefabStore(serializer).save(service.createAsset("hero", hero()), file)
        rename(clip, "hello.skanim")
        rename(controller, "welcome.controller.json")

        val animator = service.instantiate(PrefabStore(serializer).load(file)).animator()

        assertPlays(animator, AssetsManager(serializer, logger))
    }

    private fun saveHeroWithControllerClip() {
        val graph = AnimationControllerAsset(
            "greeter", "Greet", listOf(StateDef("Greet", "wave")), clips = listOf(clip.absolutePath),
        )
        val saved = asset("clips.controller.json", graph.withClipReferences(project).toJson())
        val hero = GameObject("Hero").addComponent(Animator().apply { controllerPath = saved.absolutePath })
        save(Scene("Main").apply { addChild(hero) })
    }

    private fun assertPlaysControllerClip(animator: Animator, assets: AssetsManager) {
        animator.resolveAnimationsFromPaths(assets, logger)
        assertTrue(animator.resolveController(logger, skeleton, assets::readText), "the controller loads")
        assertEquals(listOf("wave" to 2f), animator.controllerClips.map { it.name to it.duration })
        assertEquals("Greet", animator.stateMachine?.currentState)
    }

    @Test
    fun ControllerClips_SavedAsGuids_OnlyForProjectFiles() {
        val model = asset("run.fbx", "")
        val engineClip = "engine:Animations/Showcase/ShowcaseWarp.skanim"
        val missing = "Assets/Animations/gone.skanim"
        val graph = AnimationControllerAsset(
            "c", "Greet", listOf(StateDef("Greet", "")),
            clips = listOf(clip.absolutePath, "Assets/Animations/run.fbx", engineClip, missing),
        )

        val saved = graph.withClipReferences(project)

        assertEquals(listOf(guid(clip), guid(model), engineClip, missing), saved.clips)
        assertEquals(saved, saved.withClipReferences(project), "a GUID stays as it is")
    }

    @Test
    fun RenamedControllerClip_ReopenedScene_StillPlaysIt() {
        saveHeroWithControllerClip()
        rename(clip, "hello.skanim")

        assertPlaysControllerClip(load().animator(), AssetsManager(Serializer(paths), logger))
    }

    @Test
    fun ExportedGame_RenamedControllerClip_PlaysFromThePack() {
        saveHeroWithControllerClip()
        rename(clip, "hello.skanim")

        val assets = exportedAssets()
        val animator = checkNotNull(assets.resolve<Scene>("Scenes/Main.scene")) { "scene not packed" }.animator()

        assertPlaysControllerClip(animator, assets)
    }

    private fun exportedAssets(): AssetsManager {
        val projectFile = File(project, "Game.skateproject").apply { writeText("{}") }
        val game = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        assertTrue(AssetsPacker(logger, gameStringsDir = File(dir, "no-strings")).pack(game, outputDir = out))
        assertTrue(project.renameTo(File(dir, "Hidden")), "the game has only the pack")

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val assets = AssetsManager(Serializer(AssetPaths()), logger)
        assets.initAssetsResolver(atlas, ByteArrayPackSource(bin), headerSize)
        return assets
    }

    @Test
    fun ExportedGame_RenamedControllerAndClip_PlaysFromThePack() {
        saveHero()
        rename(clip, "hello.skanim")
        rename(controller, "welcome.controller.json")

        val assets = exportedAssets()
        val animator = checkNotNull(assets.resolve<Scene>("Scenes/Main.scene")) { "scene not packed" }.animator()

        assertEquals("Assets/Animations/welcome.controller.json", animator.controllerPath)
        assertEquals("Assets/Animations/hello.skanim", animator.animations.single().path)
        val packedClip = assets.resolveAnimation(animator.animations.single().path)
        assertEquals("wave", packedClip?.name, "as the game's scene load does")
        assertPlays(animator, assets)
    }
}
