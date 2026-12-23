package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.operations.headlessEditorSession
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
        serializer.decodeFile<Scene>(FileKind.SCENE, text).also { manager.openScene(it, forceSingle = true) }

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
    }
}
