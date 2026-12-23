package com.pafoid.skate.engine.gameplay.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestReward
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.InputContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val P1 = DEFAULT_SKILL_PROFILE
private const val STEP = 0.1f

/** Skills on a headless engine: its own systems, input and saves, with no set-up call. */
class SkillsFeatureTest {
    @TempDir
    lateinit var saveDir: File

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
        skills.define(SKILLS)
        skills.addPoints(P1, 5)
    }
    private val input = requireNotNull(engine.systemManager.getSystem<InputSystem>())
    private var hero = GameObject("Hero")

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun level(): Scene = Scene("Level").apply {
        val stats = StatsComponent(mutableListOf("speed=10", "mana=50"))
        addChild(
            GameObject("Hero").addComponent(InputStateComponent()).addComponent(stats)
                .addComponent(SkillsComponent(slots = mutableListOf("${SkillSlots.SLOT_1}=focus"))),
        )
    }

    private fun play(scene: Scene) {
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
        scene.isRunning = true
        hero = requireNotNull(scene.findByName("Hero"))
        step()
    }

    private fun step(times: Int = 1) = repeat(times) { engine.stepSimulation(STEP) }

    private fun press(action: String) {
        input.scripted.set(action, 1f)
        step()
        input.scripted.set(action, 0f)
        step()
    }

    private fun stat(name: String) = requireNotNull(hero.getComponent<StatsComponent>()).set.value(name)

    @Test
    fun Passive_SurvivesSaveLoadAndRestart() {
        val scene = level()
        val atLaunch = engine.serializer.encode(scene)
        play(scene)
        engine.skills.unlock(P1, "feet")
        step()
        assertEquals(15f, stat("speed"))

        val saves = engine.openGameSaves("SkillsFeatureTest", saveDir)
        saves.save("slot", scene)
        engine.skills.refund(P1, "feet")
        step()
        assertEquals(10f, stat("speed"))
        assertTrue(saves.load("slot", scene))
        step()
        assertEquals(15f, stat("speed"), "after a load")

        play(engine.serializer.decode<Scene>(atLaunch))
        assertEquals(15f, stat("speed"), "after a restart")
    }

    @Test
    fun Slot_ItsActionUsesTheSkillAndAPauseHoldsTheCooldown() {
        play(level())
        engine.skills.unlock(P1, "focus")
        press(SkillSlots.SLOT_1)
        assertEquals(30f, stat("mana"))
        assertEquals(20f, stat("speed"))

        press(SkillSlots.SLOT_1)
        assertEquals(30f, stat("mana"), "still cooling down")
        val left = engine.skills.progress(P1).cooldown("focus")
        engine.setPaused(true)
        step(20)
        assertEquals(left, engine.skills.progress(P1).cooldown("focus"))
        engine.setPaused(false)

        step(20)
        assertEquals(0f, engine.skills.progress(P1).cooldown("focus"))
        assertEquals(10f, stat("speed"))
    }

    @Test
    fun Cooldown_IsKeptInTheSave() {
        val scene = level()
        play(scene)
        engine.skills.unlock(P1, "focus")
        press(SkillSlots.SLOT_1)
        val left = engine.skills.progress(P1).cooldown("focus")
        val saves: GameSaves = engine.openGameSaves("SkillsFeatureTest", saveDir)
        val save = saves.capture(scene)
        engine.skills.reset()
        saves.apply(save, scene)
        assertEquals(left, engine.skills.progress(P1).cooldown("focus"))
    }

    @Test
    fun PrivateProgress_IsNotSavedAndALoadLeavesItAlone() {
        val npc = "${PRIVATE_SKILL_PROFILE}7"
        engine.skills.grant(npc, "feet")
        val save = SaveGame().also(engine.skills::write)
        engine.skills.grant(npc, "feet")
        engine.skills.read(save)
        assertEquals(2, engine.skills.progress(npc).rank("feet"))
        engine.skills.reset()
        engine.skills.read(save)
        assertEquals(0, engine.skills.progress(npc).rank("feet"))
    }

    @Test
    fun QuestRewards_PayTheNamedProfileOncePerCompletion() {
        BuiltInFeatures.install(engine)
        val rewards = listOf(
            QuestReward(SkillRewards.XP, amount = 150),
            QuestReward(SkillRewards.POINTS, "rival", 2),
            QuestReward("coins", amount = 9),
        )
        engine.quests.define(QuestSet(listOf(QuestDefinition("rescue", "t", "d", rewards = rewards))))
        engine.quests.start("rescue")
        assertEquals(2, engine.skills.progress(P1).level)
        assertEquals(50, engine.skills.progress(P1).xp)
        assertEquals(6, engine.skills.progress(P1).points)
        assertEquals(2, engine.skills.progress("rival").points)

        val saves = engine.openGameSaves("SkillsFeatureTest", saveDir)
        val save = saves.capture(Scene("S"))
        saves.apply(save, Scene("S"))
        assertEquals(6, engine.skills.progress(P1).points)
        assertEquals(50, engine.skills.progress(P1).xp)
    }

    @Test
    fun QuestRewards_AQuestThatCompletesWhileLoadingIsPaid() {
        val saves = engine.openGameSaves("SkillsFeatureTest", saveDir)
        val before = saves.capture(Scene("S"))
        val rewards = listOf(QuestReward(SkillRewards.POINTS, amount = 3))
        engine.quests.define(
            QuestSet(listOf(QuestDefinition("new", "t", "d", autoStart = true, rewards = rewards))),
        )
        saves.apply(before, Scene("S"))
        assertEquals(8, engine.skills.progress(P1).points)
    }

    @Test
    fun SlotKeys_ClashWithNoOtherGameplayAction() {
        val taken = input.actionMap.definitions()
            .filter { it.context in setOf(InputContext.GAMEPLAY, SkateActions.CONTEXT) && it.id !in SkillSlots.ids }
            .flatMap { it.defaults } + ControlSchemes.all.flatMap { it.bindings.values.flatten() }
        val slots = SkillSlots.ids.map { requireNotNull(input.actionMap.definition(it), { it }).defaults }
        assertTrue(taken.size > SkillSlots.ids.size)
        assertEquals(emptySet<String>(), slots.flatten().map(ActionBinding::sourceId).toSet() intersect
            taken.map(ActionBinding::sourceId).toSet())
        assertEquals(slots.flatten().size, slots.flatten().map(ActionBinding::sourceId).toSet().size)
    }

    private companion object {
        val SKILLS = SkillSet(
            trees = listOf(SkillTree("body", "body")),
            skills = listOf(
                SkillDefinition(
                    "feet", "body", "feet.name", "feet.desc", maxRank = 3,
                    modifiers = listOf(SkillModifier("speed", StatOp.ADD, 5f)),
                ),
                SkillDefinition(
                    "focus", "body", "focus.name", "focus.desc", column = 1,
                    active = ActiveSkill(1f, "mana", 20f, 1f, listOf(SkillModifier("speed", StatOp.MULTIPLY, 2f))),
                ),
            ),
            levels = LevelCurve(maxLevel = 5, baseXp = 100),
        )
    }
}
