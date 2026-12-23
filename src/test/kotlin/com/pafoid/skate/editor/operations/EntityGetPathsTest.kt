package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** `entity.get` shows asset paths as the scene file stores them, and `component.set` takes them back unchanged. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EntityGetPathsTest {
    private val dir = createTempDirectory("skate-entity-get").toFile()
    private val session = emptyHeadlessEditorSession()
    private val engineFile: File
    private val projectFile: File

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Paths")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        check(created is OpResult.Ok) { "$created" }
        val paths = session.engine.serializer.assetPaths
        engineFile = paths.engineDefaults.resolve(EngineDefaults.Models.CUBE)!!
        projectFile = File(session.project.getProjectDirectory(), "Assets/Materials/Red.mat").apply {
            parentFile.mkdirs()
            writeText("{}")
        }
        // In memory, as a loaded scene holds them: absolute files.
        val scene = session.scenes.single()
        scene.addChild(GameObject("Engine").addComponent(RenderComponent(materialPath = engineFile.absolutePath)))
        scene.addChild(GameObject("Project").addComponent(RenderComponent(materialPath = projectFile.absolutePath)))
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun materialPath(entity: String): String {
        val args = buildJsonObject { put("scene", session.scenes.single().name); put("path", entity) }
        val result = QueryOps.entityGet.invoke(session, args)
        assertTrue(result is OpResult.Ok, "$result")
        return values((result as OpResult.Ok).data, "materialPath").single()
    }

    /** Every string under [key], anywhere in [element]. */
    private fun values(element: JsonElement, key: String): List<String> = when (element) {
        is JsonObject -> element.flatMap { (k, v) ->
            if (k == key && v is JsonPrimitive) listOf(v.content) else values(v, key)
        }
        is JsonArray -> element.flatMap { values(it, key) }
        else -> emptyList()
    }

    @Test
    fun EntityGet_ShowsEngineDefaultsAsEngineReferences_AndProjectFilesRelative() {
        assertEquals(EngineDefaults.Models.CUBE, materialPath("Engine"))
        assertEquals("Assets/Materials/Red.mat", materialPath("Project"))
    }

    @Test
    fun EntityGet_ListsTheRigsBoneNames_NotTheirMatrices() {
        val rig = Skeleton(Bone(0, "Hips").apply { addChild(Bone(1, "Spine")) }, 2)
        val scene = session.scenes.single()
        scene.addChild(GameObject("Rigged").addComponent(RenderComponent(`3dModel`("rig.glb", skeleton = rig))))

        val args = buildJsonObject { put("scene", scene.name); put("path", "Rigged") }
        val result = QueryOps.entityGet.invoke(session, args)

        val data = (result as OpResult.Ok).data as JsonObject
        assertEquals(listOf("Hips", "Spine"), (data["bones"] as JsonArray).map { (it as JsonPrimitive).content })
        assertFalse(data.toString().contains("inverseBindMatrix"))
    }

    @Test
    fun ComponentSet_WithTheValueEntityGetShows_ChangesNothing() {
        val result = ComponentOps.set.invoke(session, buildJsonObject {
            put("scene", session.scenes.single().name)
            put("entity", "Engine")
            put("component", "RenderComponent")
            put("fields", buildJsonObject { put("materialPath", materialPath("Engine")) })
        })
        assertTrue(result is OpResult.Ok, "$result")
        val entity = session.scenes.single().children.single { it.name == "Engine" }
        val held = entity.getComponent<RenderComponent>()!!.materialPath
        assertEquals(engineFile.absolutePath, held, "resolved as a loaded scene holds it")
        val changed = (result as OpResult.Ok).data.jsonObject["changed"]?.jsonPrimitive?.content
        assertEquals("false", changed, "$result")
    }

    @Test
    fun GuidField_EntityGetShowsThePath_AndComponentSetHoldsTheGuid() {
        val file = File(session.project.getProjectDirectory(), "Assets/Data/AI/guard.aiprofile").apply {
            parentFile.mkdirs()
            writeText(AiProfile().encode())
        }
        val scene = session.scenes.single()
        val ai = AiComponent()
        scene.addChild(GameObject("Guard").addComponent(ai))
        fun set(value: String) = ComponentOps.set.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("entity", "Guard")
            put("component", "AiComponent")
            put("fields", buildJsonObject { put("tuningAsset", value) })
        })

        assertTrue(set("Assets/Data/AI/guard.aiprofile") is OpResult.Ok)

        val guid = AssetMeta.read(file)?.guid?.value
        assertEquals(guid, ai.tuningAsset)
        val args = buildJsonObject { put("scene", scene.name); put("path", "Guard") }
        val shown = values((QueryOps.entityGet.invoke(session, args) as OpResult.Ok).data, "tuningAsset").single()
        assertEquals("Assets/Data/AI/guard.aiprofile", shown)
        val again = set(shown)
        assertEquals("false", (again as OpResult.Ok).data.jsonObject["changed"]?.jsonPrimitive?.content, "$again")
    }
}
