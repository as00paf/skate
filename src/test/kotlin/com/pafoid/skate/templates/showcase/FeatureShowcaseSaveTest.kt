package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.operations.HeadlessPlayEngine
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSnapshot
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.CurrencyRows
import com.pafoid.skate.engine.ui.QuestRows
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIListComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestInstance.Lifecycle
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

@TestInstance(Lifecycle.PER_CLASS)
class FeatureShowcaseSaveTest {
    private val dir = createTempDirectory("skate-save-size").toFile()
    private val root = File(create().projectPath).parentFile
    private val file = File(root, "Scenes/${FeatureShowcase.SCENE_NAME}.scene")
    private val original = file.readText()
    private val session = headlessEditorSession(root)
    private val serializer = session.engine.serializer
    private val manager = session.engine.sceneManager

    private fun create() = ProjectCreator(Serializer()).create(
        "Save", dir, NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false),
        PrefabsGenerator(Engine(), loadAssets = false),
    ).getOrThrow()

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun open(text: String): Scene =
        serializer.decodeFile<Scene>(FileKind.SCENE, text).also {
            it.sourceFile = file
            manager.openScene(it, forceSingle = true)
        }

    private fun save(scene: Scene, snapshot: SceneSnapshot? = null): String {
        assertTrue(manager.saveScene(scene, file.parent, snapshot))
        manager.flushSaves()
        return file.readText()
    }

    private fun all(node: GameObject): List<GameObject> = node.children.flatMap { listOf(it) + all(it) }

    private fun bones(scene: Scene) = all(scene).mapNotNull { go ->
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
        skeleton?.let { go.name to it.getAllBones().map { bone -> bone.name } }
    }

    private fun materials(scene: Scene) = all(scene).mapNotNull { it.getComponent<RenderComponent>()?.material }

    private fun sizes(text: String): Map<String, Int> {
        val total = sortedMapOf<String, Int>()
        fun walk(node: JsonObject) {
            node["components"]?.jsonArray?.forEach { total.merge(typeOf(it), it.toString().length, Int::plus) }
            node["children"]?.jsonArray?.forEach { walk(it.jsonObject) }
        }
        walk(Json.parseToJsonElement(text).jsonObject)
        return total
    }

    private fun typeOf(component: JsonElement) =
        component.jsonObject.getValue("type").jsonPrimitive.content.substringAfterLast('.')

    @Test
    fun UnchangedShowcase_SavedTwice_KeepsItsSizeAndGivesTheSameBytes() {
        val scene = open(original)
        assertTrue(bones(scene).size > 20, "the rigs are loaded")

        val first = save(scene)
        val before = sizes(original)
        val grown = sizes(first).filter { (type, size) -> size > (before[type] ?: 0) + SMALL_CHANGE }

        assertEquals(emptyMap<String, Int>(), grown, "component types that grew, before: $before")
        assertTrue(abs(first.length - original.length) < original.length / 100, "${original.length} -> ${first.length}")
        assertEquals(first, save(scene), "a second save of the same scene")
        assertEquals(first, save(open(first)), "a save after reopening")
    }

    @Test
    fun SavedShowcase_Reopened_HasTheSameRigsAndMaterials_AndNoNewOverrides() {
        val scene = open(original)
        val rigs = bones(scene)
        val materials = materials(scene)
        val overrides = overrideKeys(scene)
        val text = save(scene)

        val reopened = open(text)

        assertEquals(rigs, bones(reopened))
        assertEquals(materials, materials(reopened))
        assertEquals(overrides, overrideKeys(scene), "saving captures no override nobody made")
        assertEquals(overrides, overrideKeys(reopened))
    }

    @Test
    fun EditorFrames_ThenSave_ChangeNoUiElement() {
        file.writeText(original)
        HeadlessPlayEngine(ProjectFileReader.read(Serializer(), findProjectFile(root))).use { player ->
            val engine = player.engine
            engine.uiAuthoring = true
            val scene = engine.sceneManager.openScenes.single { it.name == FeatureShowcase.SCENE_NAME }
            engine.sceneManager.switchScene(scene)
            repeat(EDITOR_FRAMES) { engine.update(1f / 60f) }
            val placed = all(scene).mapNotNull { it.getComponent<UIElementComponent>()?.placement }
            assertTrue(placed.size > 60, "the maps placed ${placed.size} markers")
            assertTrue(placed.any { it.visible }, "a marker shows on the map")
            val rows = all(scene).mapNotNull { it.getComponent<UIListComponent>()?.computedItems }.flatten()
            val data = setOf(QuestRows.AVAILABLE_KEY, CurrencyRows.ROW_KEY, CurrencyRows.SHOP_ROW_LIMITED_KEY)
            val keys = rows.map { it.key }.toSet()
            assertTrue(keys.containsAll(data), "rows of the project's quests, currency and shop: $keys")

            assertTrue(engine.sceneManager.saveScene(scene, file.parent))
            engine.sceneManager.flushSaves()

            val before = uiComponents(original)
            val after = uiComponents(file.readText())
            assertTrue(before.size > 70, "${before.size} UI objects")
            assertEquals(before.keys, after.keys)
            val changed = before.filter { (guid, ui) -> after[guid] != ui }.values.map { "$it" }
            assertEquals(emptyList<String>(), changed)
        }
    }

    private fun uiComponents(text: String): Map<String, List<JsonElement>> {
        val found = linkedMapOf<String, List<JsonElement>>()
        fun walk(node: JsonObject) {
            val ui = node["components"]?.jsonArray.orEmpty()
                .filter { it.jsonObject.getValue("type").jsonPrimitive.content.startsWith(UI_PACKAGE) }
            if (ui.isNotEmpty()) found[node.getValue("guid").jsonPrimitive.content] = ui
            node["children"]?.jsonArray?.forEach { walk(it.jsonObject) }
        }
        walk(Json.parseToJsonElement(text).jsonObject)
        return found
    }

    private fun overrideKeys(scene: Scene) =
        all(scene).mapNotNull { go -> go.getComponent<PrefabInstance>()?.let { go.name to it.overrides.keys.toSet() } }

    @Test
    fun SteppedSave_OfTheShowcase_WritesTheSameBytes() {
        val scene = open(original)
        val whole = save(scene)
        val snapshot = manager.snapshotForSave(scene)
        while (!snapshot.advance(0)) Unit

        assertEquals(whole, save(scene, snapshot))
    }

    @Test
    fun GrownShowcase_WithSkeletonsAndLoadedValuesInTheFile_Loads_AndShrinksOnSave() {
        val clean = save(open(original))
        val scene = open(clean)
        val rigs = bones(scene)
        val skeletons = all(scene).mapNotNull { go ->
            go.getComponent<SkeletonComponent>()?.let { go.guid to serializer.json.encodeToJsonElement(it).jsonObject }
        }.toMap()
        val root = grow(Json.parseToJsonElement(clean).jsonObject, skeletons)
        val grown = serializer.json.encodeToString(JsonObject.serializer(), root)
        assertTrue(grown.length > clean.length * 3, "${clean.length} -> ${grown.length}")

        val loaded = open(grown)

        assertEquals(rigs, bones(loaded))
        assertEquals(clean, save(loaded))
    }

    private fun grow(node: JsonObject, skeletons: Map<String, JsonObject>): JsonObject {
        val own = skeletons[node["guid"]?.jsonPrimitive?.content]
        val components = node.getValue("components").jsonArray.map { component ->
            val rigged = own != null && typeOf(component) == "RenderComponent"
            if (rigged) withSkeleton(component.jsonObject, own) else component
        }
        val type = JsonPrimitive(SkeletonComponent::class.qualifiedName)
        val added = listOfNotNull(own?.let { JsonObject(mapOf("type" to type) + it) })
        val children = node.getValue("children").jsonArray.map { grow(it.jsonObject, skeletons) }
        val lists = mapOf("components" to JsonArray(components + added), "children" to JsonArray(children))
        return JsonObject(node + lists)
    }

    private fun withSkeleton(render: JsonObject, skeleton: JsonObject): JsonObject {
        val bones = skeleton.getValue("pose").jsonObject.getValue("skeleton")
        val model = JsonObject(render.getValue("model").jsonObject + ("skeleton" to bones))
        return JsonObject(render + ("model" to model))
    }

    private companion object {
        const val SMALL_CHANGE = 200
        const val EDITOR_FRAMES = 5
        const val UI_PACKAGE = "com.pafoid.skate.engine.ui."
    }
}
