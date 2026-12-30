package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.Platform
import com.pafoid.skate.engine.platform.SteamAchievement
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.showcase.FeatureShowcase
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

    private val service get() = session.engine.achievements

    @BeforeEach
    fun fresh() {
        Platform.services = NoOpPlatformServices()
        session.project.steam = SteamSettings(achievements = listOf(SteamAchievement("FIRST", "One")))
        AchievementOps.file(session).writeText(
            AchievementSet(
                listOf(
                    AchievementDefinition("one", "t", "d", steamName = "FIRST"),
                    AchievementDefinition("two", "t", "d", goal = 3),
                ),
            ).encode(),
        )
        AchievementOps.service(session).reset()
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

    private fun steamUnlocked() = Platform.services.achievements.isUnlocked("FIRST")

    @Test
    fun List_ShowsTheShowcaseAchievements() {
        AchievementOps.file(session).writeText(FeatureShowcase.achievementSet().encode())

        val ids = (ok(AchievementOps.list)["achievements"] as JsonArray)
            .map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(listOf("showcase.stars", "showcase.trophy"), ids)
    }

    @Test
    fun Define_ChangesTheRunningGameAndTheFile_AndUndoes() {
        service.report("two", 2)
        assertTrue(call(AchievementOps.define, """{"set":{"achievements":[{"id":"renamed","titleKey":"t",
            "descriptionKey":"d","goal":2}]}}""").changed)
        service.report("renamed", 2)
        assertTrue(service.isUnlocked("renamed"))
        val written = AchievementSet.decode(AchievementOps.file(session).readText())
        assertEquals(listOf("renamed"), written.achievements.map { it.id })

        assertTrue(session.undo())
        assertEquals(mapOf("one" to false, "two" to false), states())
        assertEquals(2, service.progress("two"), "progress the edit dropped comes back")
    }

    @Test
    fun Define_RefusesARepeatedId_AndKeepsTheFile() {
        val before = AchievementOps.file(session).readText()
        val twice = """{"id":"a","titleKey":"t","descriptionKey":"d"}"""
        assertTrue(call(AchievementOps.define, """{"set":{"achievements":[$twice,$twice]}}""") is OpResult.Failed)
        assertEquals(before, AchievementOps.file(session).readText())
    }

    @Test
    fun Unlock_UnlocksTheLinkedSteamAchievement_AndUndoesBoth() {
        assertTrue(call(AchievementOps.unlock, """{"id":"one"}""").changed)
        assertEquals(mapOf("one" to true, "two" to false), states())
        assertTrue(steamUnlocked())
        assertFalse(call(AchievementOps.unlock, """{"id":"one"}""").changed, "already unlocked: no undo step")

        assertTrue(session.undo())
        assertEquals(mapOf("one" to false, "two" to false), states())
        assertFalse(steamUnlocked())
    }

    @Test
    fun Undo_KeepsASteamAchievementUnlockedBefore() {
        Platform.services.achievements.unlock("FIRST")
        ok(AchievementOps.unlock, """{"id":"one"}""")
        assertTrue(session.undo())
        assertTrue(steamUnlocked())
    }

    @Test
    fun Reset_ClearsOneOrAll_AndUndoesAsOneStep() {
        ok(AchievementOps.unlock, """{"id":"one"}""")
        service.report("two", 2)

        assertTrue(call(AchievementOps.reset).changed)
        assertEquals(0, service.progress("two"))
        assertFalse(steamUnlocked())
        assertFalse(call(AchievementOps.reset).changed)

        assertTrue(session.undo())
        assertEquals(2, service.progress("two"))
        assertTrue(steamUnlocked())

        assertTrue(call(AchievementOps.reset, """{"id":"two"}""").changed)
        assertEquals(mapOf("one" to true, "two" to false), states())
    }

    @Test
    fun GameUnlock_UnlocksTheLinkedSteamAchievement() {
        service.report("one")
        assertTrue(steamUnlocked())
    }

    @Test
    fun UnknownAchievement_IsRefusedWithTheDefinedOnes() {
        val result = call(AchievementOps.unlock, """{"id":"NOPE"}""")
        assertTrue(result is OpResult.Failed && "one, two" in result.message, result.toString())
    }
}
