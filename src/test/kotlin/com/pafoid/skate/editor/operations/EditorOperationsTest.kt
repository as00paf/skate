package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EditorOperationsTest {
    private val dir = createTempDirectory("skate-ops").toFile()
    private val projectFile: File = run {
        val engine = Engine()
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(engine, loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun ok(op: Operation<*>, vararg args: Pair<String, Any>): JsonObject {
        val json = JsonObject(args.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString()) })
        val result = op.invoke(session, json)
        assertTrue(result is OpResult.Ok, "${op.id}: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    @Test
    fun Headless_OpensTheProjectWithReferenceOnlyAssets() {
        assertTrue(session.engine.assetsManager.referenceOnly)
        assertEquals(projectFile.absoluteFile, session.projectFile)
        assertFalse(session.hasChanges)
    }

    @Test
    fun ProjectInfo_And_SceneList_DescribeTheProject() {
        val info = ok(QueryOps.projectInfo)
        assertEquals("Ops", info.getValue("name").jsonPrimitive.content)
        assertTrue(info["missingReferences"] is JsonArray)
        val scenes = ok(QueryOps.sceneList).getValue("scenes").jsonArray
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }
        assertTrue("FeatureShowcase" in scenes, "$scenes")
    }

    @Test
    fun SceneEntities_And_EntityGet_ReadTheScene() {
        val tree = ok(QueryOps.sceneEntities, "scene" to "FeatureShowcase").toString()
        assertTrue(tree.contains("\"path\":\"[Physics] Area/[Physics] Box_0\"") && tree.contains("RigidBody3D"), tree)
        val box = ok(QueryOps.entityGet, "scene" to "FeatureShowcase", "path" to "[Physics] Area/[Physics] Box_0")
        assertTrue(box.toString().contains("Box_0"))

        val missing = QueryOps.entityGet.invoke(session, JsonObject(mapOf("scene" to JsonPrimitive("FeatureShowcase"), "path" to JsonPrimitive("Nope"))))
        assertEquals(OpResult.Failed("Entity 'Nope' not found in scene 'FeatureShowcase'"), missing)
        assertTrue(QueryOps.sceneEntities.invoke(session, JsonObject(mapOf("scene" to JsonPrimitive("Nope")))) is OpResult.Failed)
    }

    @Test
    fun Validate_And_Logs_Report() {
        val report = ok(QueryOps.validate)
        assertTrue(report.getValue("valid").jsonPrimitive.boolean)
        val missing = report.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
            .filter { "Missing asset" in it }
        assertEquals(emptyList<String>(), missing)
        assertTrue(ok(QueryOps.logs, "limit" to 5).getValue("logs").jsonArray.size <= 5)
    }

    @Test
    fun Arguments_AreCheckedAgainstTheParams() {
        assertEquals(OpResult.Failed("scene.entities requires 'scene'"), QueryOps.sceneEntities.invoke(session, JsonObject(emptyMap())))
        assertEquals(
            OpResult.Failed("Unknown argument 'x' for project.info"),
            QueryOps.projectInfo.invoke(session, JsonObject(mapOf("x" to JsonPrimitive(1)))),
        )
        assertEquals(OpResult.Failed("'limit' must be an integer"), QueryOps.logs.invoke(session, JsonObject(mapOf("limit" to JsonPrimitive("many")))))
    }

    @Test
    fun AnEdit_MakesChangesThatSaveAndUndoClear() {
        val edit = object : Command {
            override fun execute() = Unit
            override fun undo() = Unit
            override fun getDisplayName() = "Test edit"
            override fun getTargetName(): String? = null
        }
        session.execute(edit)
        assertTrue(session.hasChanges)
        assertTrue(session.undo())
        assertFalse(session.hasChanges)
        assertTrue(session.redo())
        session.save()
        assertFalse(session.hasChanges)
        assertTrue(File(projectFile.parentFile, "Scenes/FeatureShowcase.scene").isFile)
    }

    @Test
    fun Headless_ReportsAProjectThatCannotOpen() {
        assertThrows<OpFailure> { headlessEditorSession(File(dir, "missing")) }
        val empty = File(dir, "empty").also { it.mkdirs() }
        assertEquals("No .skateproject file found in ${empty.path}", assertThrows<OpFailure> { headlessEditorSession(empty) }.message)
    }
}
