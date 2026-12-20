package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.ResetAchievementCommand
import com.pafoid.skate.editor.commands.project.UnlockAchievementCommand
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AchievementOpsTest {
    private val dir = createTempDirectory("skate-achievement-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val previous = Platform.services

    @BeforeEach
    fun fresh() {
        Platform.services = NoOpPlatformServices()
        val defined = listOf(SteamAchievement("FIRST", "One"), SteamAchievement("SECOND"))
        session.project.steam = SteamSettings(achievements = defined)
    }

    @AfterEach
    fun restore() {
        Platform.services = previous
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String = "{}"): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String = "{}"): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data as JsonObject
    }

    private fun states(): Map<String, Boolean> =
        (ok(AchievementOps.list)["achievements"] as JsonArray).associate {
            val row = it.jsonObject
            row.getValue("id").jsonPrimitive.content to row.getValue("unlocked").jsonPrimitive.boolean
        }

    @Test
    fun Registry_ListsTheAchievementOperations() {
        assertEquals(
            listOf("achievements.list", "achievements.unlock", "achievements.reset"),
            EditorOperations.all.map { it.id }.filter { it.startsWith("achievements.") },
        )
    }

    @Test
    fun Unlock_ChangesTheState_AndUndoes() {
        assertEquals(mapOf("FIRST" to false, "SECOND" to false), states())

        assertTrue(call(AchievementOps.unlock, """{"id":"FIRST"}""").changed)
        assertEquals(mapOf("FIRST" to true, "SECOND" to false), states())
        val again = call(AchievementOps.unlock, """{"id":"FIRST"}""")
        assertFalse(again.changed, "already unlocked: nothing on the history")

        assertTrue(session.undo())
        assertEquals(mapOf("FIRST" to false, "SECOND" to false), states())
    }

    @Test
    fun Reset_LocksOneOrAll_AndUndoesAsOneStep() {
        ok(AchievementOps.unlock, """{"id":"FIRST"}""")
        ok(AchievementOps.unlock, """{"id":"SECOND"}""")

        assertTrue(call(AchievementOps.reset, """{"id":"FIRST"}""").changed)
        assertEquals(mapOf("FIRST" to false, "SECOND" to true), states())

        assertTrue(call(AchievementOps.reset).changed)
        assertEquals(mapOf("FIRST" to false, "SECOND" to false), states())
        assertFalse(call(AchievementOps.reset).changed)

        assertTrue(session.undo())
        assertEquals(mapOf("FIRST" to false, "SECOND" to true), states())
    }

    @Test
    fun UnknownAchievement_IsRefusedWithTheDefinedOnes() {
        val result = call(AchievementOps.unlock, """{"id":"NOPE"}""")
        assertTrue(result is OpResult.Failed && "FIRST" in result.message, result.toString())
        assertTrue(call(AchievementOps.unlock) is OpResult.Failed)
    }

    @Test
    fun Commands_OnlyTouchWhatDiffers() {
        val achievements = Platform.services.achievements
        achievements.unlock("A")
        val unlock = UnlockAchievementCommand(achievements, listOf("A", "B"))
        unlock.execute()
        unlock.undo()
        assertTrue(achievements.isUnlocked("A"), "A was unlocked before the command and stays so")
        assertFalse(achievements.isUnlocked("B"))
        assertTrue(ResetAchievementCommand(achievements, listOf("B")).isNoOp)
    }
}
