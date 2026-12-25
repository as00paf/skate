package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.assetstore.StorePaths
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.io.path.createTempDirectory

class OpenSceneFollowsFilesTest {
    private val dir = createTempDirectory("open-scene-files").toFile()
    private lateinit var root: File
    private lateinit var session: EditorSession

    private val scene get() = session.scenes.first()
    private val table get() = scene.findFirstByName(TABLE).orFail()
    private val render get() = table.requireComponent<RenderComponent>()
    private val modelFile get() = File(render.model.orFail().path)

    @BeforeEach
    fun openProject() {
        val settings = NewProjectSettings(copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Follow", dir, settings, prefabs).getOrThrow()
        root = File(project.projectPath).parentFile
        session = headlessEditorSession(root)
    }

    @AfterEach
    fun close() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun ok(op: Operation<*>, args: String) {
        val result = op.invoke(session, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun file(path: String, bytes: ByteArray = byteArrayOf(0)) = File(root, path).apply {
        parentFile.mkdirs()
        writeBytes(bytes)
        session.projects.assetRegistry().orFail().register(this)
    }

    private fun guid(file: File): String = AssetMeta.read(file).orFail().guid.value

    private fun place(model: File, setUp: GameObject.() -> Unit = {}) {
        val loaded = session.engine.assetsManager.loadModel(model.absolutePath)
        val placed = GameObject(TABLE).addComponent(Transform()).addComponent(RenderComponent(loaded)).apply(setUp)
        session.run(EntityOps.create, EntityOps.Create(EntityOps.SceneRef.of(scene), listOf(placed), null))
    }

    private fun save() = ok(SaveOps.saveScene, """{"scene": "${scene.name}"}""")

    private fun saveTwiceAndReopen(): String {
        save()
        save()
        val saved = scene.sourceFile.orFail()
        session.close()
        session = headlessEditorSession(root)
        return saved.readText()
    }

    private fun assertSavedById(text: String, vararg files: File) = files.forEach {
        assertTrue(it.isFile, "$it exists")
        assertTrue(text.contains("\"${guid(it)}\""), "${it.name} is saved as its ID")
    }

    private fun assertShows(file: File) {
        assertEquals(file.canonicalFile, modelFile.canonicalFile)
        assertEquals(emptyList<String>(), session.engine.assetsManager.missingReferences)
    }

    private fun storeImport(resolution: String) {
        val staging = StorePaths.stagingDir(root, "polyhaven", "Table", resolution)
        staging.mkdirs()
        File(staging, "Table_$resolution.gltf").writeText(triangle)
        val path = staging.relativeTo(root).invariantSeparatorsPath
        val name = "Table_$resolution.gltf"
        ok(
            AssetOps.importStoreAsset,
            """{"request": {"providerId": "polyhaven", "sourceId": "Table", "title": "Table", "license": "cc0",
            "variant": "$resolution", "format": "GLTF", "stagingDir": "$path",
            "entries": [{"stagedPath": "$name", "targetPath": "$name"}]}}""",
        )
    }

    private fun stored(resolution: String) = File(root, "Assets/Models/table/Table_$resolution.gltf")

    @Test
    fun StoreUpdate_PlacedModel_IsSavedByIdAndShownAfterReopen_ThroughUndoAndRedo() {
        storeImport("1k")
        val id = guid(stored("1k"))
        place(stored("1k"))

        storeImport("2k")
        assertFalse(stored("1k").exists())
        assertEquals(id, guid(stored("2k")))
        assertShows(stored("2k"))
        assertTrue(session.undo())
        assertShows(stored("1k"))
        assertTrue(session.redo())
        assertShows(stored("2k"))

        assertSavedById(saveTwiceAndReopen(), stored("2k"))
        assertShows(stored("2k"))
    }

    @Test
    fun StoreUpdateUndone_PlacedModel_IsSavedByIdAndShownAfterReopen() {
        storeImport("1k")
        place(stored("1k"))
        storeImport("2k")

        assertTrue(session.undo())

        assertSavedById(saveTwiceAndReopen(), stored("1k"))
        assertShows(stored("1k"))
    }

    @Test
    fun RenamedModel_PlacedInTheOpenScene_IsSavedByIdAndShownAfterReopen_ThroughUndoAndRedo() {
        val model = file("Assets/Models/chair.gltf", triangle.toByteArray())
        val renamed = File(model.parentFile, "stool.gltf")
        place(model)

        ok(ProjectFileOps.rename, """{"path": "Assets/Models/chair.gltf", "newName": "stool.gltf"}""")
        assertShows(renamed)
        assertTrue(session.undo())
        assertShows(model)
        assertTrue(session.redo())

        assertSavedById(saveTwiceAndReopen(), renamed)
        assertShows(renamed)
    }

    @Test
    fun RenamedModel_ThenANewFileWithTheOldName_ThePlacedModelKeepsItsOwnId() {
        file("Assets/Models/chair.gltf", triangle.toByteArray())
        place(File(root, "Assets/Models/chair.gltf"))
        ok(ProjectFileOps.rename, """{"path": "Assets/Models/chair.gltf", "newName": "stool.gltf"}""")
        file("Assets/Models/chair.gltf", triangle.toByteArray())

        saveTwiceAndReopen()

        assertShows(File(root, "Assets/Models/stool.gltf"))
    }

    @Test
    fun RenamedFolder_TexturesAndSoundsOfTheOpenScene_FollowIt() {
        val model = file("Assets/Pack/chair.gltf", triangle.toByteArray())
        val texture = file("Assets/Pack/wood.png")
        val sounds = listOf(file("Assets/Pack/creak.wav"), file("Assets/Pack/snap.wav"))
        place(model) {
            val image = session.engine.assetsManager.getTexture(texture.absolutePath)
            requireComponent<RenderComponent>().material = Material(baseColorTexture = image)
            addComponent(AudioComponent(sounds[0].absolutePath, clips = sounds.map { it.absolutePath }))
        }

        ok(ProjectFileOps.rename, """{"path": "Assets/Pack", "newName": "Furniture"}""")
        val moved = (listOf(model, texture) + sounds).map { File(root, "Assets/Furniture/${it.name}") }

        assertSavedById(saveTwiceAndReopen(), *moved.toTypedArray())
        assertShows(moved.first())
        val audio = table.requireComponent<AudioComponent>()
        assertEquals(moved.drop(2), audio.clips.map(::File))
        assertEquals(moved[1], File(render.material?.baseColorTexture?.filePath.orFail()))
    }

    @Test
    fun RenamedModelOfAPrefab_AddsNoOverride_AndLaterEditsOfTheInstanceAreKept() {
        val model = file("Assets/Models/chair.gltf", triangle.toByteArray())
        val serializer = session.engine.serializer
        val source = GameObject(TABLE).addComponent(Transform())
            .addComponent(RenderComponent(session.engine.assetsManager.loadModel(model.absolutePath)))
        val prefab = File(root, "Assets/Prefabs/chair.prefab")
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("chair", source), prefab)
        val instance = PrefabService(serializer).instantiate(PrefabStore(serializer).load(prefab))
        session.run(EntityOps.create, EntityOps.Create(EntityOps.SceneRef.of(scene), listOf(instance), null))
        save()

        ok(ProjectFileOps.rename, """{"path": "Assets/Models/chair.gltf", "newName": "stool.gltf"}""")
        file("Assets/Models/chair.gltf", triangle.toByteArray())
        render.castShadow = false
        save()

        val overrides = table.requireComponent<PrefabInstance>().overrides.keys
        assertEquals(listOf("castShadow"), overrides.map { PrefabOverrideKey.parse(it).third })
        saveTwiceAndReopen()
        assertShows(File(root, "Assets/Models/stool.gltf"))
        assertFalse(render.castShadow)
    }

    @Test
    fun RenamedSound_OfAChildAndAComponentAddedToAPrefabInstance_FollowsInTheirOverrides() {
        val sound = file("Assets/Sounds/creak.wav")
        val serializer = session.engine.serializer
        val service = PrefabService(serializer)
        val asset = service.createAsset("table", GameObject(TABLE).addComponent(Transform()))
        val prefab = File(root, "Assets/Prefabs/table.prefab")
        PrefabStore(serializer).save(asset, prefab)
        val instance = service.instantiate(asset).addComponent(AudioComponent(sound.absolutePath))
        instance.addChild(GameObject("Drawer").addComponent(AudioComponent(sound.absolutePath)))
        session.run(EntityOps.create, EntityOps.Create(EntityOps.SceneRef.of(scene), listOf(instance), null))
        save()

        ok(ProjectFileOps.rename, """{"path": "Assets/Sounds/creak.wav", "newName": "squeak.wav"}""")

        val overrides = table.requireComponent<PrefabInstance>().overrides
        assertEquals(setOf(PrefabOverrideKey.Change.ADDED), overrides.keys.map(PrefabOverrideKey::changeOf).toSet())
        assertEquals(2, overrides.size)
        overrides.forEach { (key, value) ->
            assertTrue(value.toString().contains("squeak.wav"), key)
            assertFalse(value.toString().contains("creak.wav"), key)
        }
        val renamed = File(root, "Assets/Sounds/squeak.wav")
        val edited = GameObject(TABLE).addComponent(Transform()).apply { tag = "Edited" }
        val text = saveTwiceAndReopen()
        assertSavedById(text, renamed)
        assertFalse(text.contains("creak.wav"))
        session.close()
        PrefabStore(serializer).save(service.createAsset("table", edited), prefab)
        session = headlessEditorSession(root)

        assertEquals("Edited", table.tag)
        listOf(table, table.children.single()).forEach {
            assertEquals(renamed, File(it.requireComponent<AudioComponent>().soundFilePath))
        }
    }

    companion object {
        private const val TABLE = "Table"

        private val triangle: String = run {
            val corners = ByteBuffer.allocate(CORNERS.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
            CORNERS.forEach(corners::putFloat)
            val data = Base64.getEncoder().encodeToString(corners.array())
            """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]}],
            "bufferViews":[{"buffer":0,"byteLength":36}],
            "buffers":[{"byteLength":36,"uri":"data:application/octet-stream;base64,$data"}]}"""
        }
        private val CORNERS get() = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
    }
}
