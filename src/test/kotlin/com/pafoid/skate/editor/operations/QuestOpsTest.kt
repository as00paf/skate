package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class QuestOpsTest {
    private val dir = createTempDirectory("skate-quest-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    private val twoQuests = """
        {"quests":[
          {"id":"stars","titleKey":"t","descriptionKey":"d","autoStart":true,
           "objectives":[{"id":"collect","descriptionKey":"c","goal":3},{"id":"reach","descriptionKey":"r"}]},
          {"id":"next","titleKey":"t2","descriptionKey":"d2","requires":["stars"],
           "objectives":[{"id":"o","descriptionKey":"o"}]}
        ]}
    """.trimIndent()

    @BeforeEach
    fun fresh() {
        QuestOps.file(session).delete()
        call(QuestOps.define, """{"set":{"quests":[]}}""")
        session.engine.quests.reset()
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String = "{}"): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun states(): Map<String, String> {
        val result = call(QuestOps.list) as OpResult.Ok
        return (result.data.jsonObject["quests"] as JsonArray).associate {
            it.jsonObject.getValue("id").jsonPrimitive.content to it.jsonObject.getValue("state").jsonPrimitive.content
        }
    }

    @Test
    fun Registry_ListsTheQuestOperations() {
        assertEquals(
            listOf("quests.list", "quests.define", "quests.start", "quests.complete", "quests.fail", "quests.reset"),
            EditorOperations.all.map { it.id }.filter { it.startsWith("quests.") },
        )
    }

    @Test
    fun Define_WritesTheFile_AndUndoes() {
        assertTrue(call(QuestOps.define, """{"set":$twoQuests}""").changed)
        assertEquals(setOf("stars", "next"), states().keys)
        assertTrue(QuestSet.decode(QuestOps.file(session).readText()).quests.size == 2)
        assertTrue(session.undo())
        assertTrue(states().isEmpty())
    }

    @Test
    fun Define_RefusesAnInvalidSet() {
        val bad = """{"id":"a","titleKey":"t","descriptionKey":"d","requires":["zz"]}"""
        val result = call(QuestOps.define, """{"set":{"quests":[$bad]}}""")
        assertTrue(result is OpResult.Failed, result.toString())
        assertTrue(states().isEmpty())
    }

    @Test
    fun StateOps_ProgressAQuest_AndUndo() {
        call(QuestOps.define, """{"set":$twoQuests}""")
        assertEquals("ACTIVE", states().getValue("stars"))
        assertEquals("LOCKED", states().getValue("next"))

        assertTrue(call(QuestOps.complete, """{"quest":"stars","objective":"collect"}""").changed)
        assertTrue(call(QuestOps.complete, """{"quest":"stars","objective":"reach"}""").changed)
        assertEquals("COMPLETED", states().getValue("stars"))
        assertEquals("AVAILABLE", states().getValue("next"))

        assertTrue(call(QuestOps.start, """{"quest":"next"}""").changed)
        assertEquals("ACTIVE", states().getValue("next"))
        assertTrue(session.undo())
        assertEquals("AVAILABLE", states().getValue("next"))

        assertTrue(call(QuestOps.reset).changed)
        assertEquals("AVAILABLE", states().getValue("stars"))
    }

    @Test
    fun StateOps_RefuseWrongStateOrUnknownIds() {
        call(QuestOps.define, """{"set":$twoQuests}""")
        assertTrue(call(QuestOps.start, """{"quest":"next"}""") is OpResult.Failed)
        assertTrue(call(QuestOps.fail, """{"quest":"zz"}""") is OpResult.Failed)
        assertTrue(call(QuestOps.complete, """{"quest":"stars","objective":"zz"}""") is OpResult.Failed)
        assertTrue(call(QuestOps.fail, """{"quest":"stars"}""").changed)
        assertEquals("FAILED", states().getValue("stars"))
    }
}
