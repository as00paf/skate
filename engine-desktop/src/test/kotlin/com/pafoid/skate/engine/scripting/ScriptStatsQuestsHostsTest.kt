package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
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
import kotlin.test.assertTrue

class ScriptStatsQuestsHostsTest {
    private val events = EventSystem()
    private val logger = LoggerService()
    private val playerStats = stats("strength=4", "damage=strength*2", "speed=10")
    private val quests = QuestService(publish = { events.publish(it) }).apply {
        define(
            QuestSet(
                listOf(
                    QuestDefinition(
                        "stars", "q.stars", "q.stars.d",
                        objectives = listOf(
                            ObjectiveDefinition("collect", "o.collect", goal = 3),
                            ObjectiveDefinition("reach", "o.reach"),
                        ),
                    ),
                    QuestDefinition("later", "q.later", "q.later.d", requires = listOf("stars")),
                    QuestDefinition(
                        "race", "q.race", "q.race.d",
                        objectives = listOf(ObjectiveDefinition("win", "o.win")),
                    ),
                ),
            ),
        )
    }

    private fun stats(vararg lines: String) =
        StatsComponent(lines.toMutableList()).apply { publisher = events::publish }

    private fun play(host: ScriptHost, path: String, source: String): ScriptingSystem {
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(quests = quests),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        val player = GameObject("Player").addComponent(Transform()).addComponent(playerStats)
        scene.addChild(player.addComponent(ScriptComponent(path)))
        scene.addChild(GameObject("Rival").addComponent(Transform()).addComponent(stats("speed=7")))
        scripting.init(scene)
        scene.isRunning = true
        repeat(2) { scripting.update(DT) }
        return scripting
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }

    private fun checkSameResults(host: ScriptHost, path: String, source: String) {
        play(host, path, source)
        val said = said()
        assertEquals(EXPECTED, said.filter { it.startsWith("T ") }, said.toString())
        assertTrue(said.any { "Unknown stat 'missing'" in it }, said.toString())
        playerStats.set.update(6f)
        assertEquals(12f, playerStats.set.value("strength"), "the timed modifier expired, the others stay")
    }

    @Test
    fun Kotlin_StatsAndQuests_GiveTheSharedResults() = checkSameResults(KotlinScriptHost(), "p.kts", KOTLIN)

    @Test
    fun Lua_StatsAndQuests_GiveTheSharedResults() = checkSameResults(LuaScriptHost(), "p.lua", LUA)

    @Test
    fun TypeScript_StatsAndQuests_GiveTheSharedResults() = typeScript { checkSameResults(it, "p.ts", TYPESCRIPT) }

    @Test
    fun Lua_StatsOfNoEntity_ReportsTheLine() {
        play(LuaScriptHost(), "p.lua", "function onCreate(ctx)\n  ctx.stats.of(ctx.scene.find('Nobody'))\nend")
        assertTrue(said().any { "entity expected" in it && "p.lua:2" in it }, said().toString())
    }

    @Test
    fun TypeScript_StatsOfNoEntity_ReportsTheLine() = typeScript {
        play(it, "p.ts", "export function onCreate(ctx: any) {\n  ctx.stats.of(ctx.scene.find('Nobody'));\n}")
        assertTrue(said().any { "entity expected" in it && "p.ts:2" in it }, said().toString())
    }

    private fun typeScript(check: (ScriptHost) -> Unit) {
        val host = TypeScriptHost()
        try {
            check(host)
        } finally {
            host.close()
        }
    }

    private companion object {
        const val DT = 1f / 60f

        val EXPECTED = listOf(
            "T strength=6 base=6 damage=12",
            "T strength=32 damage=64",
            "T rage=2 speed=15",
            "T removed=1 strength=28",
            "T rival=8.5 none=0 missing=0",
            "T later=locked stars=available",
            "T stars=active collect=2",
            "T stars=completed later=available",
            "T race=failed",
            "T changed damage 8 12",
            "T event damage 8 12",
            "T completed stars",
            "T quest event stars",
        )

        val KOTLIN = """
            var frame = 0
            var first = true
            var firstEvent = true
            fun n(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()
            onCreate { ctx ->
                ctx.stats.onChanged { stat, old, new ->
                    if (first) ctx.log.info("T changed " + stat + " " + n(old) + " " + n(new))
                    first = false
                }
                ctx.events.on("stats.changed") { e ->
                    e as com.pafoid.skate.engine.scripting.api.ScriptStatChange
                    if (firstEvent) ctx.log.info("T event " + e.stat + " " + n(e.old) + " " + n(e.new))
                    firstEvent = false
                }
                ctx.quests.onCompleted { id -> ctx.log.info("T completed " + id) }
                ctx.events.on("quests.completed") { id -> ctx.log.info("T quest event " + id) }
            }
            onUpdate { ctx, _ ->
                frame++
                if (frame == 1) {
                    val s = ctx.stats
                    s.setBase("strength", 6f)
                    ctx.log.info("T strength=" + n(s.get("strength")) + " base=" + n(s.base("strength")) + " damage=" + n(s.get("damage")))
                    s.addModifier("strength", "add", 2f, "buff")
                    s.addModifier("strength", "multiply", 2f, "pad", 5f)
                    s.addModifier("strength", "multiply", 2f)
                    ctx.log.info("T strength=" + n(s.get("strength")) + " damage=" + n(s.get("damage")))
                    val rage = ScriptStatModifier("speed", "percentAdd", 0.25f, stackKey = "rage", maxStacks = 2)
                    repeat(3) { s.addModifier(rage) }
                    val fast = n(s.get("speed"))
                    ctx.log.info("T rage=" + s.removeBySource("rage") + " speed=" + fast)
                    s.addModifier("strength", "add", 1f, "extra")
                    ctx.log.info("T removed=" + s.removeBySource("buff") + " strength=" + n(s.get("strength")))
                    s.removeBySource("extra")
                    val rival = ctx.scene.find("Rival")!!
                    s.of(rival).setBase("speed", 8.5f)
                    s.setBase("missing", 1f)
                    ctx.log.info("T rival=" + n(s.of(rival).get("speed")) + " none=" + s.removeBySource("nobody") + " missing=" + n(s.get("missing")))
                    val q = ctx.quests
                    ctx.log.info("T later=" + q.state("later") + " stars=" + q.state("stars"))
                    q.start("stars")
                    q.report("stars", "collect", 2)
                    ctx.log.info("T stars=" + q.state("stars") + " collect=" + q.progress("stars", "collect"))
                    q.report("stars", "collect")
                    q.complete("stars", "reach")
                    ctx.log.info("T stars=" + q.state("stars") + " later=" + q.state("later"))
                    q.start("race")
                    q.fail("race")
                    ctx.log.info("T race=" + q.state("race"))
                    q.report("missing", "x")
                }
            }
        """.trimIndent()

        val LUA = """
            local frame, first, firstEvent = 0, true, true
            function onCreate(ctx)
              ctx.stats.onChanged(function(stat, old, new)
                if first then ctx.log.info("T changed " .. stat .. " " .. old .. " " .. new) end
                first = false
              end)
              ctx.events.on("stats.changed", function(e)
                if firstEvent then ctx.log.info("T event " .. e.stat .. " " .. e.old .. " " .. e.new) end
                firstEvent = false
              end)
              ctx.quests.onCompleted(function(id) ctx.log.info("T completed " .. id) end)
              ctx.events.on("quests.completed", function(id) ctx.log.info("T quest event " .. id) end)
            end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame ~= 1 then return end
              local s = ctx.stats
              s.setBase("strength", 6)
              ctx.log.info("T strength=" .. s.get("strength") .. " base=" .. s.base("strength") .. " damage=" .. s.get("damage"))
              s.addModifier("strength", "add", 2, "buff")
              s.addModifier("strength", "multiply", 2, "pad", 5)
              s.addModifier("strength", "multiply", 2)
              ctx.log.info("T strength=" .. s.get("strength") .. " damage=" .. s.get("damage"))
              local rage = { stat = "speed", op = "percentAdd", amount = 0.25, stackKey = "rage", maxStacks = 2 }
              for i = 1, 3 do s.addModifier(rage) end
              local fast = s.get("speed")
              ctx.log.info("T rage=" .. s.removeBySource("rage") .. " speed=" .. fast)
              s.addModifier("strength", "add", 1, "extra")
              ctx.log.info("T removed=" .. s.removeBySource("buff") .. " strength=" .. s.get("strength"))
              s.removeBySource("extra")
              local rival = ctx.scene.find("Rival")
              s.of(rival).setBase("speed", 8.5)
              s.setBase("missing", 1)
              ctx.log.info("T rival=" .. s.of(rival).get("speed") .. " none=" .. s.removeBySource("nobody") .. " missing=" .. s.get("missing"))
              local q = ctx.quests
              ctx.log.info("T later=" .. q.state("later") .. " stars=" .. q.state("stars"))
              q.start("stars")
              q.report("stars", "collect", 2)
              ctx.log.info("T stars=" .. q.state("stars") .. " collect=" .. q.progress("stars", "collect"))
              q.report("stars", "collect")
              q.complete("stars", "reach")
              ctx.log.info("T stars=" .. q.state("stars") .. " later=" .. q.state("later"))
              q.start("race")
              q.fail("race")
              ctx.log.info("T race=" .. q.state("race"))
              q.report("missing", "x")
            end
        """.trimIndent()

        val TYPESCRIPT = """
            let frame = 0, first = true, firstEvent = true;
            export function onCreate(ctx: any) {
              ctx.stats.onChanged((stat: string, old: number, now: number) => {
                if (first) ctx.log.info("T changed " + stat + " " + old + " " + now);
                first = false;
              });
              ctx.events.on("stats.changed", (e: any) => {
                if (firstEvent) ctx.log.info("T event " + e.stat + " " + e.old + " " + e.new);
                firstEvent = false;
              });
              ctx.quests.onCompleted((id: string) => ctx.log.info("T completed " + id));
              ctx.events.on("quests.completed", (id: string) => ctx.log.info("T quest event " + id));
            }
            export function onUpdate(ctx: any, dt: number) {
              if (++frame !== 1) return;
              const s = ctx.stats;
              s.setBase("strength", 6);
              ctx.log.info("T strength=" + s.get("strength") + " base=" + s.base("strength") + " damage=" + s.get("damage"));
              s.addModifier("strength", "add", 2, "buff");
              s.addModifier("strength", "multiply", 2, "pad", 5);
              s.addModifier("strength", "multiply", 2);
              ctx.log.info("T strength=" + s.get("strength") + " damage=" + s.get("damage"));
              const rage = { stat: "speed", op: "percentAdd", amount: 0.25, stackKey: "rage", maxStacks: 2 };
              for (let i = 0; i < 3; i++) s.addModifier(rage);
              const fast = s.get("speed");
              ctx.log.info("T rage=" + s.removeBySource("rage") + " speed=" + fast);
              s.addModifier("strength", "add", 1, "extra");
              ctx.log.info("T removed=" + s.removeBySource("buff") + " strength=" + s.get("strength"));
              s.removeBySource("extra");
              const rival = ctx.scene.find("Rival");
              s.of(rival).setBase("speed", 8.5);
              s.setBase("missing", 1);
              ctx.log.info("T rival=" + s.of(rival).get("speed") + " none=" + s.removeBySource("nobody") + " missing=" + s.get("missing"));
              const q = ctx.quests;
              ctx.log.info("T later=" + q.state("later") + " stars=" + q.state("stars"));
              q.start("stars");
              q.report("stars", "collect", 2);
              ctx.log.info("T stars=" + q.state("stars") + " collect=" + q.progress("stars", "collect"));
              q.report("stars", "collect");
              q.complete("stars", "reach");
              ctx.log.info("T stars=" + q.state("stars") + " later=" + q.state("later"));
              q.start("race");
              q.fail("race");
              ctx.log.info("T race=" + q.state("race"));
              q.report("missing", "x");
            }
        """.trimIndent()
    }
}
