package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RunProgressTest {
    private val dir = createTempDirectory("skate-run-progress").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }.apply { online = HeadlessOnline("") }

    @AfterAll
    fun cleanup() {
        session.close()
        Online.shutdown()
        runCatching { dir.deleteRecursively() }
    }

    private fun invoke(op: Operation<*>, args: JsonObject): JsonObject {
        val result = op.invoke(session, args)
        assertTrue(result is OpResult.Ok, "$result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun createProject(): File {
        val project = buildJsonObject {
            put("name", "Progress")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        }
        invoke(ProjectLifecycleOps.create, project)
        val online = """{"settings":{"gameId":"progress","leaderboards":[{"id":"laps","order":"ascending",
            |"minScore":1000,"maxScore":600000,"display":"timeMs"}]}}""".trimMargin()
        invoke(ProjectSettingsOps.setOnlineSettings, Json.parseToJsonElement(online).jsonObject)
        session.save()
        return session.projectFile.parentFile
    }

    @Test
    fun ScenarioRun_EachScenarioStartsWithNoProgressAndAnEmptyLocalBoard() {
        val root = createProject()
        fun write(path: String, text: String) = File(root, path).apply { parentFile.mkdirs() }.writeText(text)
        write(
            "Assets/Data/game.achievements",
            """{"achievements":[{"id":"jumper","titleKey":"t","descriptionKey":"d","goal":5}]}""",
        )
        write(
            "Assets/Data/game.quests",
            """{"quests":[{"id":"first","titleKey":"t","descriptionKey":"d","autoStart":true,
                "objectives":[{"id":"jump","descriptionKey":"d","goal":3}]}]}""",
        )
        write("Assets/Data/game.currencies", """{"currencies":[{"id":"coins","nameKey":"n","initial":5}]}""")
        write("Assets/Scripts/Progress.kts", PROGRESS_SCRIPT)
        for (name in listOf("first", "second")) {
            write(
                "${ScenarioFiles.DIR}/$name${ScenarioFiles.EXTENSION}",
                """{"frames": 6, "expect": {"pass": ["TEST Empty", "TEST Changed", "TEST Ranked"]}}""",
            )
        }
        val holder = GameObject("Progress").addComponent(Transform())
            .addComponent(ScriptComponent("Assets/Scripts/Progress.kts"))
        session.scenes.single().addChild(holder)

        val report = invoke(ScenarioOps.run, JsonObject(emptyMap()))

        assertEquals(2, report.getValue("passed").jsonPrimitive.int, "$report")
    }

    @Test
    fun StartEmpty_LeavesAPlayersOwnSavesAndProgressAlone() {
        val engine = Engine()
        engine.openGameSaves("Mine", File(dir, "Player/Saves"))
        engine.currency.define(CurrencySet(listOf(CurrencyDefinition("coins", "n"))))
        engine.currency.add("coins", 7)

        RunSaves.startEmpty(engine)

        assertEquals(7L, engine.currency.balance("coins"))
    }

    @Test
    fun StartEmpty_ClearsTheSkillsAnEarlierRunUnlocked() {
        val engine = Engine()
        val saves = RunSaves.redirect(engine, "Skills")
        try {
            val quick = SkillDefinition("quick", "body", "n", "d")
            engine.skills.define(SkillSet(listOf(SkillTree("body", "t")), listOf(quick)))
            engine.skills.addPoints(DEFAULT_SKILL_PROFILE, 3)
            assertTrue(engine.skills.unlock(DEFAULT_SKILL_PROFILE, "quick"))

            RunSaves.startEmpty(engine)

            val progress = engine.skills.progress()
            assertEquals(0 to 0, progress.rank("quick") to progress.points)
        } finally {
            RunSaves.delete(saves)
        }
    }

    private companion object {
        val PROGRESS_SCRIPT = """
            fun read(ctx: ScriptContext) = listOf(ctx.achievements.progress("jumper"), ctx.quests.state("first"),
                ctx.quests.progress("first", "jump"), ctx.currency.balance("coins")).joinToString(" ")

            onCreate { ctx ->
                val before = read(ctx)
                ctx.achievements.report("jumper", 2)
                ctx.quests.report("first", "jump", 2)
                ctx.currency.add("coins", 10)
                if (read(ctx) == "2 active 2 15") ctx.log.info("TEST Changed: PASS")
                ctx.leaderboards.top("laps", 5) { page ->
                    val seen = before + " " + page.entries.size
                    ctx.log.info("started with " + seen)
                    if (seen == "0 active 0 5 0") ctx.log.info("TEST Empty: PASS")
                    ctx.leaderboards.submit("laps", 5000) { r ->
                        if (r.rank == 1) ctx.log.info("TEST Ranked: PASS")
                    }
                }
            }
        """.trimIndent()
    }
}
