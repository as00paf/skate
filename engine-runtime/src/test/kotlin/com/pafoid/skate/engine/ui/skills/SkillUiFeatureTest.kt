package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val P1 = DEFAULT_SKILL_PROFILE
private const val STEP = 0.1f

/** The screen and the bar on a headless engine: its own systems and actions, with no set-up call. */
class SkillUiFeatureTest {
    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
        skills.define(SKILL_UI_SET)
    }
    private val input = engine.systemManager.getSystem<InputSystem>().orFail()
    private val tree = engine.systemManager.getSystem<SkillTreeSystem>().orFail()
    private val slots = mutableListOf("${SkillSlots.SLOT_1}=dash", "${SkillSlots.SLOT_2}=focus")
    private val hero = GameObject("Hero").addComponent(PlayerController()).addComponent(InputStateComponent())
        .addComponent(StatsComponent(mutableListOf("mana=50"))).addComponent(SkillsComponent(slots = slots))
    private val bar = UiFactory.create(UiKind.SKILL_BAR)

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun play(vararg objects: GameObject) {
        val scene = Scene("Level").apply { objects.forEach(::addChild) }
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
        scene.isRunning = true
        repeat(2) { step() }
    }

    private fun step() = engine.stepSimulation(STEP)

    private fun press(action: String) {
        input.scripted.set(action, 1f)
        step()
        input.scripted.set(action, 0f)
        step()
        step()
    }

    private fun cell(action: String) = bar.part(SkillBarWidget.SLOT_PREFIX + action)

    private fun opacity(action: String) = cell(action).part(SkillBarWidget.LABEL).element().opacity

    @Test
    fun Actions_OpenTheTreeAndUnlock() {
        play(hero, UiFactory.create(UiKind.SKILL_TREE))
        press(SkillTreeWidget.ACTION)
        assertTrue(tree.isOpen)
        assertTrue(engine.systemManager.paused)
        press("ui.confirm")
        assertEquals(1, engine.skills.progress(P1).rank("feet"))
        press("ui.cancel")
        assertFalse(tree.isOpen)
        assertFalse(engine.systemManager.paused)
    }

    @Test
    fun Bar_ShowsSlotsCooldownAndWhatCannotBeUsed() {
        play(hero, bar)
        assertEquals(true, bar.getComponent<UICanvasComponent>()?.shown)
        assertEquals("dash.name", cell(SkillSlots.SLOT_1).part(SkillBarWidget.LABEL).textKey())
        assertTrue(opacity(SkillSlots.SLOT_1) < 1f, "still locked")
        assertEquals("", cell(SkillSlots.SLOT_2).part(SkillBarWidget.LABEL).textKey(), "it has an icon")
        assertTrue(cell(SkillSlots.SLOT_2).part(SkillBarWidget.ICON).element().shown)
        assertEquals("", cell(SkillSlots.SLOT_3).part(SkillBarWidget.LABEL).textKey())

        engine.skills.grant(P1, "dash")
        step()
        assertEquals(1f, opacity(SkillSlots.SLOT_1))
        press(SkillSlots.SLOT_1)
        val dash = cell(SkillSlots.SLOT_1)
        val shade = dash.part(SkillBarWidget.COOLDOWN).getComponent<UIProgressBarComponent>().orFail()
        assertTrue(shade.value > 0.9f && shade.value < 1f, "${shade.value}")
        assertEquals(listOf("4"), dash.part(SkillBarWidget.SECONDS).textArgs())
        assertEquals("", dash.part(SkillBarWidget.LABEL).textKey(), "the seconds take the name's place")
        repeat(45) { step() }
        assertEquals(0f, shade.value)
        assertEquals("", dash.part(SkillBarWidget.SECONDS).textKey())
        assertTrue(opacity(SkillSlots.SLOT_1) < 1f, "10 mana left of the 40 it costs")
    }

    @Test
    fun Bar_HidesWithoutACharacterWithSkills() {
        play(bar)
        assertEquals(false, bar.getComponent<UICanvasComponent>()?.shown)
    }

    @Test
    fun OpenKeys_ClashWithNoOtherGameplayAction() {
        play(hero, UiFactory.create(UiKind.SKILL_TREE), UiFactory.create(UiKind.INVENTORY_SCREEN))
        val gameplay = setOf(InputContext.GAMEPLAY, SkateActions.CONTEXT)
        val definitions = input.actionMap.definitions().filter { it.context in gameplay }
        val taken = definitions.filter { it.id != SkillTreeWidget.ACTION }.flatMap { it.defaults } +
            ControlSchemes.all.flatMap { it.bindings.values.flatten() }
        val open = definitions.single { it.id == SkillTreeWidget.ACTION }.defaults
        assertEquals(2, open.size)
        assertEquals(
            emptySet<String>(),
            open.map(ActionBinding::sourceId).toSet() intersect taken.map(ActionBinding::sourceId).toSet(),
        )
    }
}
