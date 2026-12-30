package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestReward
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptQuestRewardsHostsTest {
    private val events = EventSystem()
    private val logger = LoggerService()
    private val quests = QuestService(publish = { events.publish(it) }).apply {
        val quest = QuestDefinition(
            "stars", "q.stars", "q.stars.d",
            objectives = listOf(ObjectiveDefinition("collect", "o.collect")),
            rewards = listOf(QuestReward("xp", amount = 50), QuestReward("currency", "coin", 25)),
        )
        define(QuestSet(listOf(quest)))
    }
    private val currency = CurrencyService(publish = { events.publish(it) }).apply {
        define(CurrencySet(listOf(CurrencyDefinition("coin", "c", initial = 20))))
    }
    private val achievements = AchievementService(publish = { events.publish(it) }).apply {
        define(AchievementSet(listOf(AchievementDefinition("shots", "a.shots", "a.shots.d", goal = 7))))
    }

    private fun checkPaid(host: ScriptHost, path: String, source: String) {
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(quests = quests, currency = currency, achievements = achievements),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        scene.addChild(GameObject("Player").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        scripting.update(DT)
        quests.start("stars")
        quests.complete("stars", "collect")
        repeat(3) { scripting.update(DT) }

        val said = logger.logs.map { it.message.substringAfter("] ") }
        val expected = listOf("T goal=7 missing=0 none=0", "T xp [] 50", "T currency [coin] 25")
        assertEquals(expected, said.filter { it.startsWith("T ") }, said.toString())
        assertEquals(45, currency.balance("coin"), "the script pays the custom reward once: $said")
    }

    @Test
    fun Kotlin_PaysACustomQuestReward_AndReadsAnAchievementGoal() = checkPaid(KotlinScriptHost(), "p.kts", KOTLIN)

    @Test
    fun Lua_PaysACustomQuestReward_AndReadsAnAchievementGoal() = checkPaid(LuaScriptHost(), "p.lua", LUA)

    @Test
    fun TypeScript_PaysACustomQuestReward_AndReadsAnAchievementGoal() {
        val host = TypeScriptHost()
        try {
            checkPaid(host, "p.ts", TYPESCRIPT)
        } finally {
            host.close()
        }
    }

    private companion object {
        const val DT = 1f / 60f

        val KOTLIN = """
            onCreate { ctx ->
                val a = ctx.achievements
                ctx.log.info("T goal=" + a.goal("shots") + " missing=" + a.goal("nope") + " none=" + ctx.quests.rewards("nope").size)
                ctx.quests.onCompleted { quest ->
                    ctx.quests.rewards(quest).forEach {
                        ctx.log.info("T " + it.kind + " [" + it.id + "] " + it.amount)
                        if (it.kind == "currency") ctx.currency.add(it.id, it.amount.toLong())
                    }
                }
            }
        """.trimIndent()

        val LUA = """
            function onCreate(ctx)
              local a = ctx.achievements
              ctx.log.info("T goal=" .. a.goal("shots") .. " missing=" .. a.goal("nope") .. " none=" .. #ctx.quests.rewards("nope"))
              ctx.quests.onCompleted(function(quest)
                for _, reward in ipairs(ctx.quests.rewards(quest)) do
                  ctx.log.info("T " .. reward.kind .. " [" .. reward.id .. "] " .. reward.amount)
                  if reward.kind == "currency" then ctx.currency.add(reward.id, reward.amount) end
                end
              end)
            end
        """.trimIndent()

        val TYPESCRIPT = """
            export function onCreate(ctx: any) {
              const a = ctx.achievements;
              ctx.log.info("T goal=" + a.goal("shots") + " missing=" + a.goal("nope") + " none=" + ctx.quests.rewards("nope").length);
              ctx.quests.onCompleted((quest: string) => {
                for (const reward of ctx.quests.rewards(quest)) {
                  ctx.log.info("T " + reward.kind + " [" + reward.id + "] " + reward.amount);
                  if (reward.kind === "currency") ctx.currency.add(reward.id, reward.amount);
                }
              });
            }
        """.trimIndent()
    }
}
