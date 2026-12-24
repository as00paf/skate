package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.systems.StatsSystem
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.stats.StatChanged
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.engine.removeComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

private const val P1 = DEFAULT_SKILL_PROFILE
private const val STEP = 0.5f

class SkillsSystemTest {
    private val bus = EventSystem()
    private val warnings = ArrayList<String>()
    private val used = ArrayList<SkillActivated>()
    private val ready = ArrayList<SkillReady>()
    private val speeds = ArrayList<Float>()
    private val feet = skill("feet", 0).copy(maxRank = 3, modifiers = listOf(SkillModifier("speed", StatOp.ADD, 5f)))
    private val focus = skill("focus", 1).copy(
        active = ActiveSkill(
            cooldown = 1f,
            costStat = "mana",
            costAmount = 30f,
            duration = 2f,
            modifiers = listOf(
                SkillModifier("speed", StatOp.ADD, 1f),
                SkillModifier("speed", StatOp.MULTIPLY, 2f),
            ),
        ),
    )
    private val skills = SkillService({ bus.publish(it) }, { warnings += it }).also {
        it.define(SkillSet(listOf(SkillTree("body", "body")), listOf(feet, focus)))
        it.addPoints(P1, 20)
    }
    private val scene = Scene("skills").also { it.isRunning = true }
    private val statsSystem = StatsSystem(bus)
    private val system = SkillsSystem(skills, bus::publish) { warnings += it }
    private val stats = StatsComponent(mutableListOf("speed=10", "mana=100", "power=mana*2"))
    private val hero = character("Hero", SkillsComponent(), stats)

    init {
        bus.subscribe<SkillActivated> { used += it }
        bus.subscribe<SkillReady> { ready += it }
        bus.subscribe<StatChanged> { if (it.stat == "speed") speeds += it.new }
        listOf(statsSystem, system).forEach { it.init(scene) }
        step()
    }

    private fun skill(id: String, column: Int) = SkillDefinition(id, "body", "$id.name", "$id.desc", column = column)

    private fun character(name: String, skills: SkillsComponent, stats: StatsComponent? = null): GameObject {
        val go = GameObject(name).addComponent(skills)
        if (stats != null) go.addComponent(stats)
        scene.addChild(go)
        return go
    }

    private fun step(times: Int = 1) = repeat(times) {
        statsSystem.update(STEP)
        system.update(STEP)
    }

    private fun speed() = stats.set.value("speed")

    @Test
    fun Passive_EachRankRaisesTheStatOnce() {
        skills.unlock(P1, "feet")
        step(3)
        assertEquals(15f, speed())
        skills.unlock(P1, "feet")
        step()
        assertEquals(20f, speed())
        assertEquals(listOf(15f, 20f), speeds, "a rank-up never lowers the stat on the way")
    }

    @Test
    fun Passive_ARefundTakesOnlyThatRankBack() {
        repeat(2) { skills.unlock(P1, "feet") }
        step()
        skills.refund(P1, "feet")
        step()
        assertEquals(15f, speed())
    }

    @Test
    fun Passive_IsAppliedAgainWhenTheStatsAreRebuilt() {
        skills.unlock(P1, "feet")
        step()
        stats.stats[0] = "speed=50"
        step()
        assertEquals(55f, speed())
    }

    @Test
    fun Passive_FollowsAnEditedDefinition() {
        skills.unlock(P1, "feet")
        step()
        val stronger = feet.copy(modifiers = listOf(SkillModifier("speed", StatOp.ADD, 7f)))
        skills.define(skills.set.copy(skills = listOf(stronger)))
        step()
        assertEquals(17f, speed())
        skills.define(SkillSet())
        step()
        assertEquals(10f, speed())
    }

    @Test
    fun Passive_EndsWithTheComponent() {
        skills.unlock(P1, "feet")
        step()
        hero.removeComponent<SkillsComponent>()
        step()
        assertEquals(10f, speed())
    }

    @Test
    fun Passive_ASystemStartedAgainDoesNotApplyItTwice() {
        skills.unlock(P1, "feet")
        step()
        system.init(scene)
        step()
        assertEquals(15f, speed())
    }

    @Test
    fun Passive_AStatTheObjectLacksWarnsOnce() {
        stats.stats.removeAt(0)
        skills.unlock(P1, "feet")
        step(3)
        assertEquals(listOf("Skill 'feet' changes the stat 'speed', which 'Hero' does not declare"), warnings)
    }

    @Test
    fun Passive_WithoutAStatsComponentWarnsOnce() {
        hero.removeComponent<StatsComponent>()
        skills.unlock(P1, "feet")
        step(3)
        assertEquals(listOf("'Hero' has skill 'feet' but no Stats component for its bonuses"), warnings)
    }

    @Test
    fun Granted_GivesTheFirstRankOnceAndForFree() {
        character("Twin", SkillsComponent(granted = mutableListOf("feet")))
        step(3)
        assertEquals(1, skills.progress(P1).rank("feet"))
        assertEquals(20, skills.progress(P1).points)
    }

    @Test
    fun Active_SpendsCoolsDownAndExpires() {
        skills.unlock(P1, "focus")
        assertNull(system.activate(hero, "focus"))
        assertEquals(70f, stats.set.base("mana"))
        assertEquals(22f, speed(), "(10 + 1) * 2")
        assertEquals(1f, skills.progress(P1).cooldown("focus"))
        assertEquals(listOf(SkillActivated(hero, focus, 1)), used)

        assertEquals(SkillUseRefusal.COOLDOWN, system.activate(hero, "focus"))
        assertEquals(70f, stats.set.base("mana"))
        assertEquals(1, used.size)

        step(2)
        assertEquals(listOf(SkillReady(P1, focus)), ready)
        assertEquals(22f, speed(), "the bonus outlasts the cooldown")
        step(2)
        assertEquals(10f, speed())
    }

    @Test
    fun Active_UsedAgainRestartsItsBonusesWithoutStacking() {
        skills.unlock(P1, "focus")
        system.activate(hero, "focus")
        step(3)
        assertNull(system.activate(hero, "focus"))
        assertEquals(22f, speed())
        step(3)
        assertEquals(22f, speed())
        step()
        assertEquals(10f, speed())
    }

    @Test
    fun Active_EachRefusalIsReportedAndChangesNothing() {
        val events = ArrayList<Event>()
        bus.subscribe<StatChanged> { events += it }
        assertEquals(SkillUseRefusal.NO_SKILLS, system.activate(GameObject("Crate"), "focus"))
        assertEquals(SkillUseRefusal.UNKNOWN, system.activate(hero, "nope"))
        assertEquals(SkillUseRefusal.PASSIVE, system.activate(hero, "feet"))
        assertEquals(SkillUseRefusal.LOCKED, system.activate(hero, "focus"))
        assertEquals(emptyList<Event>(), events)

        skills.unlock(P1, "focus")
        stats.set.setBase("mana", 29f)
        events.clear()
        assertEquals(SkillUseRefusal.COST, system.activate(hero, "focus"))
        assertEquals(emptyList<Event>(), events)
        assertEquals(0f, skills.progress(P1).cooldown("focus"))
        assertEquals(emptyList<SkillActivated>(), used)
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun Active_ADerivedStatCannotPay() {
        val drain = focus.copy(active = ActiveSkill(costStat = "power", costAmount = 1f))
        skills.define(skills.set.copy(skills = listOf(drain)))
        skills.unlock(P1, "focus")
        repeat(2) { assertEquals(SkillUseRefusal.COST, system.activate(hero, "focus")) }
        assertEquals(listOf("'Hero' cannot pay for skills: it has no plain stat 'power'"), warnings)
    }

    @Test
    fun PrivateProgress_IsPerObjectAndEndsWithTheScene() {
        val guard = SkillsComponent(profile = " ", granted = mutableListOf("feet"))
        val thief = SkillsComponent(profile = "")
        character("Guard", guard)
        character("Thief", thief)
        step()
        assertEquals(1, skills.progress(guard.profileName).rank("feet"))
        assertEquals(0, skills.progress(thief.profileName).rank("feet"))
        assertEquals(0, skills.progress(P1).rank("feet"))

        skills.addPoints(guard.profileName, 3)
        system.init(scene)
        assertEquals(0, skills.progress(guard.profileName).points)
        assertEquals(20, skills.progress(P1).points)
    }

    @Test
    fun Slots_ThePlayersChoiceReplacesTheLine() {
        val component = SkillsComponent(slots = mutableListOf("skill.slot1 = dash", "skill.slot2=focus", "bad", "=x"))
        skills.setSlot(P1, "skill.slot1", "feet")
        assertEquals(
            mapOf("skill.slot1" to "feet", "skill.slot2" to "focus"),
            component.slotSkills(skills.progress(P1)),
        )
    }
}
