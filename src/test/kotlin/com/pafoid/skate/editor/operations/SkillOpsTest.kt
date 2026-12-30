package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkillOpsTest {
    private val dir = createTempDirectory("skate-skill-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow().projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    private val quick = """{"id":"quick","tree":"body","nameKey":"n","descriptionKey":"d","maxRank":2}"""
    private val dash = """{"id":"dash","tree":"body","nameKey":"n","descriptionKey":"d","column":1,
        "requires":[{"skill":"quick"}]}"""

    private fun set(vararg skills: String) = """{"set":{"trees":[{"id":"body","nameKey":"t"}],
        "skills":[${skills.joinToString(",")}],"levels":{"maxLevel":5,"baseXp":100,"growth":1.0}}}"""

    @BeforeEach
    fun fresh() {
        SkillOps.file(session).delete()
        session.engine.skills.reset()
        assertTrue(call(SkillOps.define, set(quick, dash)).changed)
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String = "{}"): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun failure(op: Operation<*>, args: String): String = (call(op, args) as OpResult.Failed).message

    private fun listed(args: String = "{}"): JsonObject = (call(SkillOps.list, args) as OpResult.Ok).data.jsonObject

    private fun JsonObject.number(key: String): Int = getValue(key).jsonPrimitive.int

    private fun JsonObject.skill(id: String): JsonObject =
        (getValue("skills") as JsonArray).map { it.jsonObject }.first { it["id"]?.jsonPrimitive?.content == id }

    private fun rank(id: String) = listed().skill(id).number("rank")

    @Test
    fun Registry_ListsTheSkillOperations() {
        assertEquals(
            listOf(
                "skills.list", "skills.define", "skills.rename", "skills.unlock", "skills.refund", "skills.reset",
                "skills.grant",
            ),
            EditorOperations.all.map { it.id }.filter { it.startsWith("skills.") },
        )
    }

    @Test
    fun List_GivesTheRefusalInLowercase_OnlyWhenThereIsOne() {
        call(SkillOps.grant, """{"points":1}""")
        val skills = listed()
        assertEquals("locked_by_skill", skills.skill("dash")["refusal"]?.jsonPrimitive?.content)
        assertTrue("refusal" !in skills.skill("quick"))
    }

    @Test
    fun Define_WritesTheFile_AndUndoes() {
        assertEquals(2, SkillSet.decode(SkillOps.file(session).readText()).skills.size)
        assertTrue(session.undo())
        assertEquals(emptyList<Any>(), listed()["skills"] as JsonArray)
        assertFalse(SkillOps.file(session).exists(), "the project had no skill file before")
    }

    @Test
    fun Define_TheSameSet_IsNoUndoStep() {
        assertTrue(!call(SkillOps.define, set(quick, dash)).changed)
    }

    @Test
    fun Define_RefusesAnInvalidSet() {
        assertTrue("unknown skill 'quick'" in failure(SkillOps.define, set(dash)))
        assertEquals(2, (listed()["skills"] as JsonArray).size)
    }

    @Test
    fun Define_UndoingARemovedSkill_BringsItsRanksBack() {
        call(SkillOps.grant, """{"points":3}""")
        call(SkillOps.unlock, """{"skill":"quick"}""")
        assertTrue(call(SkillOps.define, set()).changed)
        assertEquals(3, listed().number("points"))
        assertTrue(session.undo())
        assertEquals(1, rank("quick"))
        assertEquals(2, listed().number("points"))
    }

    @Test
    fun Rename_Undone_BringsTheRanksBack() {
        call(SkillOps.grant, """{"points":3}""")
        call(SkillOps.unlock, """{"skill":"quick"}""")
        assertTrue(call(SkillOps.rename, """{"skill":"quick","id":"swift"}""").changed)
        assertTrue(session.undo())
        assertEquals(1, rank("quick"))
        assertEquals(2, listed().number("points"))
    }

    @Test
    fun Progress_UnlocksRefundsAndResets_EachUndone() {
        call(SkillOps.grant, """{"points":2}""")
        assertTrue(call(SkillOps.unlock, """{"skill":"quick"}""").changed)
        assertTrue(call(SkillOps.unlock, """{"skill":"dash"}""").changed)
        assertTrue("another unlocked skill needs it" in failure(SkillOps.refund, """{"skill":"quick"}"""))

        assertTrue(call(SkillOps.refund, """{"skill":"dash"}""").changed)
        assertEquals(0, rank("dash"))
        assertTrue(session.undo())
        assertEquals(1, rank("dash"))

        assertTrue(call(SkillOps.reset).changed)
        assertEquals(0, rank("quick"))
        assertEquals(0, listed().number("points"))
        assertTrue(session.undo())
        assertEquals(1, rank("quick"))
    }

    @Test
    fun Grant_XpPassesLevels_AndUndoes() {
        assertTrue(call(SkillOps.grant, """{"xp":250}""").changed)
        assertEquals(listOf(3, 50, 2), listOf("level", "xp", "points").map { listed().number(it) })
        assertTrue(session.undo())
        assertEquals(listOf(1, 0, 0), listOf("level", "xp", "points").map { listed().number(it) })
    }

    @Test
    fun Grant_GivesARankWithoutRequirements_UntilTheLast() {
        assertTrue(call(SkillOps.grant, """{"skill":"dash"}""").changed)
        assertEquals(1, rank("dash"))
        assertTrue("last rank" in failure(SkillOps.grant, """{"skill":"dash"}"""))
    }

    @Test
    fun Profiles_KeepTheirOwnProgress() {
        call(SkillOps.grant, """{"points":4,"profile":"player2"}""")
        assertEquals(0, listed().number("points"))
        assertEquals(4, listed("""{"profile":"player2"}""").number("points"))
    }

    @Test
    fun Operations_RefuseWithAReason() {
        assertTrue("points" in failure(SkillOps.unlock, """{"skill":"quick"}"""))
        assertTrue("defined: quick, dash" in failure(SkillOps.unlock, """{"skill":"zz"}"""))
        assertTrue("no bought rank" in failure(SkillOps.refund, """{"skill":"quick"}"""))
        assertTrue("Give" in failure(SkillOps.grant, "{}"))
        assertTrue("negative" in failure(SkillOps.grant, """{"xp":-1}"""))
        assertTrue("one object" in failure(SkillOps.reset, """{"profile":"private:4"}"""))
    }

    @Test
    fun AnUnusableFile_IsReportedWithItsProblems() {
        SkillOps.file(session).writeText("""{"skills":[$quick]}""")
        assertTrue("unknown tree 'body'" in failure(SkillOps.list, "{}"))
        SkillOps.file(session).writeText("{")
        assertTrue("not a valid skill set" in failure(SkillOps.list, "{}"))
    }
}
