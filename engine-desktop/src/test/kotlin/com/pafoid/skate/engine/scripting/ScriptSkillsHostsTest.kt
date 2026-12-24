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
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.LevelCurve
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.skills.SkillUseRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.gameplay.skills.SkillsSystem
import com.pafoid.skate.engine.scripting.api.ScriptSkillRefusals
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSkillServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptSkillsHostsTest {
    private val events = EventSystem()
    private val logger = LoggerService()
    private val skills = SkillService(publish = { events.publish(it) }).apply { define(SKILLS) }
    private val playerStats = StatsComponent(mutableListOf("mana=50"))

    private fun play(host: ScriptHost, path: String, source: String) {
        val system = SkillsSystem(skills, events::publish)
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(skills = ScriptSkillServices(skills) { system }),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        scene.addChild(
            GameObject("Player").addComponent(Transform()).addComponent(SkillsComponent()).addComponent(playerStats)
                .addComponent(ScriptComponent(path)),
        )
        scene.addChild(GameObject("Rival").addComponent(Transform()).addComponent(SkillsComponent(profile = "")))
        scene.addChild(GameObject("Crate").addComponent(Transform()))
        system.init(scene)
        scripting.init(scene)
        scene.isRunning = true
        repeat(FRAMES) {
            system.update(DT)
            scripting.update(DT)
        }
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }

    private fun checkSameResults(host: ScriptHost, path: String, source: String) {
        play(host, path, source)
        val said = said()
        assertEquals(EXPECTED, said.filter { it.startsWith("T ") }, said.toString())
        assertEquals(1, said.count { "Unknown skill 'nope'" in it }, said.toString())
        assertEquals(1, said.count { "'Crate' has no Skills component" in it }, said.toString())
        assertEquals(20f, playerStats.set.value("mana"), "one dash was paid for")
        assertEquals(mapOf("skill.slot1" to "focus"), skills.progress().slots)
    }

    @Test
    fun Kotlin_Skills_GiveTheSharedResults() = checkSameResults(KotlinScriptHost(), "p.kts", KOTLIN)

    @Test
    fun Lua_Skills_GiveTheSharedResults() = checkSameResults(LuaScriptHost(), "p.lua", LUA)

    @Test
    fun TypeScript_Skills_GiveTheSharedResults() = typeScript { checkSameResults(it, "p.ts", TYPESCRIPT) }

    @Test
    fun Lua_SkillsOfNoEntity_ReportsTheLine() {
        play(LuaScriptHost(), "p.lua", "function onCreate(ctx)\n  ctx.skills.of(ctx.scene.find('Nobody'))\nend")
        assertTrue(said().any { "entity expected" in it && "p.lua:2" in it }, said().toString())
    }

    @Test
    fun TypeScript_SkillsOfNoEntity_ReportsTheLine() = typeScript {
        play(it, "p.ts", "export function onCreate(ctx: any) {\n  ctx.skills.of(ctx.scene.find('Nobody'));\n}")
        assertTrue(said().any { "entity expected" in it && "p.ts:2" in it }, said().toString())
    }

    @Test
    fun Lua_AScriptsOwnEventOfTheSameName_IsNotAnUnlock() {
        play(
            LuaScriptHost(), "p.lua",
            "function onCreate(ctx)\n  ctx.skills.onUnlocked(function(id) ctx.log.info('T ' .. id) end)\n" +
                "  ctx.events.emit('skill.unlocked', { profile = 'player', skill = 'fake', rank = 1 })\n" +
                "  ctx.skills.grant('focus')\nend",
        )
        assertEquals(listOf("T focus"), said().filter { it.startsWith("T ") }, said().toString())
    }

    @Test
    fun Refusals_TheConstantsAreTheEnginesReasons() {
        val constants = ScriptSkillRefusals::class.java.fields.filter { it.type == String::class.java }
            .map { it.get(null) }.toSet()
        val reasons = (SkillRefusal.entries + SkillUseRefusal.entries).map { it.name.lowercase() }.toSet()
        assertEquals(reasons, constants)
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
        const val DT = 0.5f
        const val FRAMES = 4

        fun skill(id: String, tree: String, column: Int) =
            SkillDefinition(id, tree, "$id.name", "$id.desc", column = column)

        val SKILLS = SkillSet(
            trees = listOf(SkillTree("body", "body"), SkillTree("mind", "mind")),
            skills = listOf(
                skill("feet", "body", 0).copy(maxRank = 2),
                skill("dash", "body", 1).copy(
                    requires = listOf(SkillRequirement("feet")),
                    active = ActiveSkill(cooldown = 1f, costStat = "mana", costAmount = 30f),
                ),
                skill("roll", "body", 2).copy(excludes = listOf("feet")),
                skill("focus", "mind", 0).copy(requiresLevel = 3, active = ActiveSkill()),
            ),
            levels = LevelCurve(maxLevel = 3, baseXp = 100, growth = 1.0, pointsPerLevel = 1, startingPoints = 1),
        )

        val EXPECTED = listOf(
            "T level=1 xp=0 next=100 points=1",
            "T feet=[] dash=[locked_by_skill] focus=[level] nope=[unknown]",
            "T feet=true dash=false rank=1 points=0",
            "T dash=[points] use=[locked] roll=[excluded] passive=[passive]",
            "T level=1 xp=40 next=60",
            "T level=3 xp=0 next=0 points=2",
            "T focus=1 back=false",
            "T dash=true feet back=false",
            "T use=true again=false why=[cooldown] left=1",
            "T dash back=true mind=false all=true points=3 feet=0 focus=1",
            "T rival dash=1 why=[cost] focus=true own dash=0",
            "T crate=false level=0 why=[no_skills] use=[no_skills]",
            "T points=5 nope=0 use=false",
            "T on unlocked feet 1",
            "T on xp 40",
            "T on xp 160",
            "T on level 2 1",
            "T on level 3 1",
            "T on unlocked focus 1",
            "T on unlocked dash 1",
            "T on activated dash 1",
            "T on used by Player: dash 1",
            "T on refunded dash 0 1",
            "T on refunded feet 0 1",
            "T on other dash",
            "T on other focus",
            "T on used by Rival: focus 1",
            "T on ready dash",
        )

        val KOTLIN = """
            var frame = 0
            onCreate { ctx ->
                val log = { text: String -> ctx.log.info("T " + text) }
                ctx.skills.onUnlocked { skill, rank -> log("on unlocked " + skill + " " + rank) }
                ctx.skills.onLevelUp { level, points -> log("on level " + level + " " + points) }
                ctx.skills.onActivated { skill, rank -> log("on activated " + skill + " " + rank) }
                fun on(name: String, handler: (Map<*, *>) -> Unit) = ctx.events.on(name) { handler(it as Map<*, *>) }
                on("skill.unlocked") { e -> if (e["profile"] != "player") log("on other " + e["skill"]) }
                on("skill.refunded") { e -> log("on refunded " + e["skill"] + " " + e["rank"] + " " + e["points"]) }
                on("skill.xp.gained") { e -> log("on xp " + e["amount"]) }
                on("skill.activated") { e ->
                    log("on used by " + (e["owner"] as ScriptEntity).name + ": " + e["skill"] + " " + e["rank"])
                }
                on("skill.ready") { e -> log("on ready " + e["skill"]) }
            }
            onUpdate { ctx, _ ->
                frame++
                if (frame == 1) {
                    val log = { text: String -> ctx.log.info("T " + text) }
                    val s = ctx.skills
                    log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext + " points=" + s.points)
                    log("feet=[" + s.canUnlock("feet") + "] dash=[" + s.canUnlock("dash") + "] focus=[" + s.canUnlock("focus") + "] nope=[" + s.canUnlock("nope") + "]")
                    log("feet=" + s.unlock("feet") + " dash=" + s.unlock("dash") + " rank=" + s.rank("feet") + " points=" + s.points)
                    log("dash=[" + s.canUnlock("dash") + "] use=[" + s.canActivate("dash") + "] roll=[" + s.canUnlock("roll") + "] passive=[" + s.canActivate("feet") + "]")
                    s.addXp(40)
                    log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext)
                    s.addXp(500)
                    log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext + " points=" + s.points)
                    s.grant("focus")
                    log("focus=" + s.rank("focus") + " back=" + s.refund("focus"))
                    log("dash=" + s.unlock("dash") + " feet back=" + s.refund("feet"))
                    log("use=" + s.activate("dash") + " again=" + s.activate("dash") + " why=[" + s.canActivate("dash") + "] left=" + s.cooldown("dash").toInt())
                    log("dash back=" + s.refund("dash") + " mind=" + s.respec("mind") + " all=" + s.respec() + " points=" + s.points + " feet=" + s.rank("feet") + " focus=" + s.rank("focus"))
                    val rival = s.of(ctx.scene.find("Rival")!!)
                    rival.grant("dash")
                    rival.grant("focus")
                    log("rival dash=" + rival.rank("dash") + " why=[" + rival.canActivate("dash") + "] focus=" + rival.activate("focus") + " own dash=" + s.rank("dash"))
                    val crate = s.of(ctx.scene.find("Crate")!!)
                    log("crate=" + crate.unlock("feet") + " level=" + crate.level + " why=[" + crate.canUnlock("feet") + "] use=[" + crate.canActivate("dash") + "]")
                    s.setSlot("skill.slot1", "focus")
                    s.setSlot("skill.slot2", "focus")
                    s.setSlot("skill.slot2", "")
                    s.addPoints(2)
                    log("points=" + s.points + " nope=" + s.rank("nope") + " use=" + s.activate("nope"))
                }
            }
        """.trimIndent()

        val LUA = """
            local frame = 0
            local function str(v) return tostring(v) end
            function onCreate(ctx)
              local function log(text) ctx.log.info("T " .. text) end
              ctx.skills.onUnlocked(function(skill, rank) log("on unlocked " .. skill .. " " .. rank) end)
              ctx.skills.onLevelUp(function(level, points) log("on level " .. level .. " " .. points) end)
              ctx.skills.onActivated(function(skill, rank) log("on activated " .. skill .. " " .. rank) end)
              ctx.events.on("skill.unlocked", function(e) if e.profile ~= "player" then log("on other " .. e.skill) end end)
              ctx.events.on("skill.refunded", function(e) log("on refunded " .. e.skill .. " " .. e.rank .. " " .. e.points) end)
              ctx.events.on("skill.xp.gained", function(e) log("on xp " .. e.amount) end)
              ctx.events.on("skill.activated", function(e) log("on used by " .. e.owner.name .. ": " .. e.skill .. " " .. e.rank) end)
              ctx.events.on("skill.ready", function(e) log("on ready " .. e.skill) end)
            end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame ~= 1 then return end
              local function log(text) ctx.log.info("T " .. text) end
              local s = ctx.skills
              log("level=" .. s.level .. " xp=" .. s.xp .. " next=" .. s.xpToNext .. " points=" .. s.points)
              log("feet=[" .. s.canUnlock("feet") .. "] dash=[" .. s.canUnlock("dash") .. "] focus=[" .. s.canUnlock("focus") .. "] nope=[" .. s.canUnlock("nope") .. "]")
              log("feet=" .. str(s.unlock("feet")) .. " dash=" .. str(s.unlock("dash")) .. " rank=" .. s.rank("feet") .. " points=" .. s.points)
              log("dash=[" .. s.canUnlock("dash") .. "] use=[" .. s.canActivate("dash") .. "] roll=[" .. s.canUnlock("roll") .. "] passive=[" .. s.canActivate("feet") .. "]")
              s.addXp(40)
              log("level=" .. s.level .. " xp=" .. s.xp .. " next=" .. s.xpToNext)
              s.addXp(500)
              log("level=" .. s.level .. " xp=" .. s.xp .. " next=" .. s.xpToNext .. " points=" .. s.points)
              s.grant("focus")
              log("focus=" .. s.rank("focus") .. " back=" .. str(s.refund("focus")))
              log("dash=" .. str(s.unlock("dash")) .. " feet back=" .. str(s.refund("feet")))
              log("use=" .. str(s.activate("dash")) .. " again=" .. str(s.activate("dash")) .. " why=[" .. s.canActivate("dash") .. "] left=" .. s.cooldown("dash"))
              log("dash back=" .. str(s.refund("dash")) .. " mind=" .. str(s.respec("mind")) .. " all=" .. str(s.respec()) .. " points=" .. s.points .. " feet=" .. s.rank("feet") .. " focus=" .. s.rank("focus"))
              local rival = s.of(ctx.scene.find("Rival"))
              rival.grant("dash")
              rival.grant("focus")
              log("rival dash=" .. rival.rank("dash") .. " why=[" .. rival.canActivate("dash") .. "] focus=" .. str(rival.activate("focus")) .. " own dash=" .. s.rank("dash"))
              local crate = s.of(ctx.scene.find("Crate"))
              log("crate=" .. str(crate.unlock("feet")) .. " level=" .. crate.level .. " why=[" .. crate.canUnlock("feet") .. "] use=[" .. crate.canActivate("dash") .. "]")
              s.setSlot("skill.slot1", "focus")
              s.setSlot("skill.slot2", "focus")
              s.setSlot("skill.slot2", "")
              s.addPoints(2)
              log("points=" .. s.points .. " nope=" .. s.rank("nope") .. " use=" .. str(s.activate("nope")))
            end
        """.trimIndent()

        val TYPESCRIPT = """
            let frame = 0;
            export function onCreate(ctx: any) {
              const log = (text: string) => ctx.log.info("T " + text);
              ctx.skills.onUnlocked((skill: string, rank: number) => log("on unlocked " + skill + " " + rank));
              ctx.skills.onLevelUp((level: number, points: number) => log("on level " + level + " " + points));
              ctx.skills.onActivated((skill: string, rank: number) => log("on activated " + skill + " " + rank));
              ctx.events.on("skill.unlocked", (e: any) => { if (e.profile !== "player") log("on other " + e.skill); });
              ctx.events.on("skill.refunded", (e: any) => log("on refunded " + e.skill + " " + e.rank + " " + e.points));
              ctx.events.on("skill.xp.gained", (e: any) => log("on xp " + e.amount));
              ctx.events.on("skill.activated", (e: any) => log("on used by " + e.owner.name + ": " + e.skill + " " + e.rank));
              ctx.events.on("skill.ready", (e: any) => log("on ready " + e.skill));
            }
            export function onUpdate(ctx: any, dt: number) {
              if (++frame !== 1) return;
              const log = (text: string) => ctx.log.info("T " + text);
              const s = ctx.skills;
              log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext + " points=" + s.points);
              log("feet=[" + s.canUnlock("feet") + "] dash=[" + s.canUnlock("dash") + "] focus=[" + s.canUnlock("focus") + "] nope=[" + s.canUnlock("nope") + "]");
              log("feet=" + s.unlock("feet") + " dash=" + s.unlock("dash") + " rank=" + s.rank("feet") + " points=" + s.points);
              log("dash=[" + s.canUnlock("dash") + "] use=[" + s.canActivate("dash") + "] roll=[" + s.canUnlock("roll") + "] passive=[" + s.canActivate("feet") + "]");
              s.addXp(40);
              log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext);
              s.addXp(500);
              log("level=" + s.level + " xp=" + s.xp + " next=" + s.xpToNext + " points=" + s.points);
              s.grant("focus");
              log("focus=" + s.rank("focus") + " back=" + s.refund("focus"));
              log("dash=" + s.unlock("dash") + " feet back=" + s.refund("feet"));
              log("use=" + s.activate("dash") + " again=" + s.activate("dash") + " why=[" + s.canActivate("dash") + "] left=" + s.cooldown("dash"));
              log("dash back=" + s.refund("dash") + " mind=" + s.respec("mind") + " all=" + s.respec() + " points=" + s.points + " feet=" + s.rank("feet") + " focus=" + s.rank("focus"));
              const rival = s.of(ctx.scene.find("Rival"));
              rival.grant("dash");
              rival.grant("focus");
              log("rival dash=" + rival.rank("dash") + " why=[" + rival.canActivate("dash") + "] focus=" + rival.activate("focus") + " own dash=" + s.rank("dash"));
              const crate = s.of(ctx.scene.find("Crate"));
              log("crate=" + crate.unlock("feet") + " level=" + crate.level + " why=[" + crate.canUnlock("feet") + "] use=[" + crate.canActivate("dash") + "]");
              s.setSlot("skill.slot1", "focus");
              s.setSlot("skill.slot2", "focus");
              s.setSlot("skill.slot2", "");
              s.addPoints(2);
              log("points=" + s.points + " nope=" + s.rank("nope") + " use=" + s.activate("nope"));
            }
        """.trimIndent()
    }
}
