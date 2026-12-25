package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val MODEL = "Assets/Models/lamp.obj"
private const val PREFAB = "Assets/Prefabs/Lamp.prefab"
private const val SCENE = "Assets/Scenes/Main.scene"
private val PREFAB_ID = "1".repeat(32)

/** A prefab with a project model, and a scene with one instance of it that overrides its position. */
class PrefabProjectFolderTest {
    @TempDir
    lateinit var temp: File

    private val project by lazy { File(temp, "here/Game") }
    private val sceneFile by lazy { File(project, SCENE) }
    private val overridden = setOf(PrefabOverrideKey.of("", "Transform#0", "translation"))

    private class Session(val root: File) {
        val serializer = Serializer(AssetPaths().apply { projectRoot = root })
        val service = PrefabService(serializer)
        private val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers { `3dModel`(firstArg<String>()) }
        }
        val scenes = SceneManager(assets, EventSystem(), serializer, mockk(relaxed = true), mockk(relaxed = true))

        fun open(): Scene {
            val file = File(root, SCENE)
            return serializer.decodeFile<Scene>(FileKind.SCENE, file.readText()).also {
                it.sourceFile = file
                scenes.openScene(it, forceSingle = true)
            }
        }

        fun saved(scene: Scene): String {
            scenes.saveSceneAs(scene, File(root, SCENE))
            return File(root, SCENE).readText()
        }
    }

    private fun Scene.lamp() = children.single { it.name == "Lamp" }
    private fun Scene.marker() = lamp().requireComponent<PrefabInstance>()

    @BeforeEach
    fun createProject() {
        val model = File(project, MODEL).apply { parentFile.mkdirs() }
        model.writeText("model")
        AssetMeta.readOrCreate(model)
        val session = Session(project)
        val lamp = GameObject("Lamp").addComponent(Transform()).addComponent(RenderComponent(`3dModel`(model.path)))
        val store = PrefabStore(session.serializer)
        store.save(session.service.createAsset(PREFAB_ID, lamp), File(project, PREFAB))
        val instance = session.service.instantiate(store.load(File(project, PREFAB)))
        instance.requireComponent<Transform>().translation.set(5f, 0f, 0f)
        sceneFile.parentFile.mkdirs()
        session.saved(Scene("Main").also { it.addChild(instance) })
    }

    @Test
    fun CopiedProject_OpensWithoutRebuilding_AndSavesTheSameSceneFile() {
        val original = sceneFile.readText()
        val copy = File(temp, "elsewhere/Copy")
        project.copyRecursively(copy)
        val session = Session(copy)

        val scene = session.open()

        assertFalse(scene.isDirty)
        assertEquals(File(copy, MODEL), File(scene.lamp().requireComponent<RenderComponent>().model.orFail().path))
        assertEquals(original, session.saved(scene))
        assertEquals(overridden, scene.marker().overrides.keys)
    }

    @Test
    fun MissingModel_ChangesNeitherTheHashNorTheOverrides_GoneOrBack() {
        val original = sceneFile.readText()
        val session = Session(project)
        val hash = session.open().marker().templateHash
        assertEquals(original, session.saved(session.scenes.currentScene.orFail()))
        val model = File(project, MODEL)

        assertEquals(true, model.delete())
        for (gone in listOf(session, Session(project))) {
            val scene = gone.open()
            assertEquals(original, gone.saved(scene))
            assertEquals(hash, scene.marker().templateHash)
            assertEquals(overridden, scene.marker().overrides.keys)
        }
        val missing = Session(project).also { it.saved(it.open()) }
        model.writeText("model")
        assertEquals(original, missing.saved(missing.open()))
    }

    @Test
    fun InstanceEditedAfterItsPrefabWasSaved_KeepsTheEditAsAnOverride() {
        val session = Session(project)
        val scene = session.open()
        val stage = session.scenes.openPrefab(File(project, PREFAB)).orFail()
        stage.prefabRoot.orFail().requireComponent<Transform>().scale.set(2f)
        session.scenes.saveScene(stage, project.path)
        scene.lamp().requireComponent<Transform>().translation.set(9f, 0f, 0f)

        session.saved(scene)

        val reopened = Session(project).open()
        assertEquals(overridden, reopened.marker().overrides.keys)
        assertEquals(Vector3f(9f, 0f, 0f), reopened.lamp().requireComponent<Transform>().translation)
        assertEquals(Vector3f(2f), reopened.lamp().requireComponent<Transform>().scale)
    }

    private fun assetFile(path: String) = File(project, path).apply {
        parentFile.mkdirs()
        writeText("{}")
    }

    /** Each asset the instance names itself, by where it names it. */
    private fun GameObject.ownAssets(session: Session): Map<String, String?> {
        val paths = session.serializer.assetPaths
        val bulb = children.single { it.name == "Bulb" }
        val shade = children.single { it.name == "Shade" }
        return mapOf(
            "field" to requireComponent<RenderComponent>().materialPath,
            "list in a child" to bulb.requireComponent<AudioComponent>().clips.single(),
            "GUID field" to requireComponent<NavigationComponent>().navData,
            "added component" to requireComponent<AudioComponent>().soundFilePath,
            "added child" to shade.requireComponent<RenderComponent>().materialPath,
        ).mapValues { (_, path) -> path?.let(paths::pathOf)?.let(paths::relativize) }
    }

    @Test
    fun AssetsOfAnInstanceRenamed_WhileItsSceneIsClosedAndThePrefabChanges_AreStillUsed() {
        val before = Session(project)
        val store = PrefabStore(before.serializer)
        val glass = assetFile("Assets/Materials/glass.skmat")
        val hum = assetFile("Assets/Sounds/hum.wav")
        val nav = assetFile("Assets/Data/lamp.nav")
        val prefab = GameObject("Lamp").addComponent(Transform()).addComponent(RenderComponent())
            .addComponent(NavigationComponent())
        prefab.addChild(GameObject("Bulb").addComponent(Transform()).addComponent(AudioComponent()))
        store.save(before.service.createAsset(PREFAB_ID, prefab), File(project, PREFAB))
        val instance = before.service.instantiate(store.load(File(project, PREFAB)))
        instance.requireComponent<RenderComponent>().materialPath = glass.path
        instance.requireComponent<NavigationComponent>().navData = nav.path
        instance.children.single().requireComponent<AudioComponent>().clips = listOf(hum.path)
        instance.addComponent(AudioComponent(soundFilePath = hum.path))
        instance.addChild(GameObject("Shade").addComponent(RenderComponent(materialPath = glass.path)))
        before.saved(Scene("Main").also { it.addChild(instance) })

        val registry = AssetRegistry(project).also { it.scan() }
        assertTrue(registry.move(glass, File(project, "Assets/Materials/Lamps/crystal.skmat")))
        assertTrue(registry.move(hum, File(project, "Assets/Sounds/buzz.wav")))
        assertTrue(registry.move(nav, File(project, "Assets/Data/light.nav")))
        prefab.requireComponent<Transform>().scale.set(2f)
        store.save(Session(project).service.createAsset(PREFAB_ID, prefab), File(project, PREFAB))

        val session = Session(project)
        val lamp = session.open().lamp()

        assertEquals(Vector3f(2f), lamp.requireComponent<Transform>().scale)
        val expected = mapOf(
            "field" to "Assets/Materials/Lamps/crystal.skmat",
            "list in a child" to "Assets/Sounds/buzz.wav",
            "GUID field" to "Assets/Data/light.nav",
            "added component" to "Assets/Sounds/buzz.wav",
            "added child" to "Assets/Materials/Lamps/crystal.skmat",
        )
        assertEquals(expected, lamp.ownAssets(session))
    }
}
