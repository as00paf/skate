package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.engine.ui.playingLevel
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f
private const val HERO = "hero"

/** The skill tree screen with the buttons of a gamepad and nothing else, through the default bindings. */
class SkillTreeGamepadTest {
    private val backend = FakeInputBackend()
    private val provider = InputProvider(mockk<LoggerService>(relaxed = true), backend).also { it.attach() }
    private val pad = FakeInputBackend.Pad("Pad")
    private val skills = SkillService().apply { define(SKILL_UI_SET) }
    private val hero = GameObject("Hero").addComponent(PlayerController()).addComponent(SkillsComponent(HERO))
    private val scene = playingLevel(UiKind.SKILL_TREE).apply { addChild(hero) }
    private val input = InputSystem(provider, EventSystem()).also { UiActions.bindDefaults(it.actionMap) }
    private var frozen = false
    private val tree = SkillTreeSystem(
        skills,
        openPressed = { input.reader.wasActionPressed(SkillTreeWidget.ACTION) },
        setFrozen = { frozen = it },
        inputContexts = { input.contexts },
        defineAction = { SkillTreeWidget.bindDefaults(input.actionMap) },
    )
    private val ui = UiInputSystem(ReaderUiInputSource(input.reader))
    private val systems = listOf(input, tree, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), ui)

    init {
        backend.plug(0, pad)
        systems.forEach { it.init(scene) }
        frame()
    }

    private fun frame() {
        systems.forEach { it.update(DT) }
        provider.endFrame()
    }

    private fun press(button: Int) {
        pad.buttons[button] = true
        frame()
        pad.buttons[button] = false
        frame()
        frame()
    }

    private fun focused() = UiTree.elements(tree.screen.orFail()).firstOrNull { it.go.uId == ui.focusedId }?.go?.name

    private fun rank(skill: String) = skills.progress(HERO).rank(skill)

    @Test
    fun Gamepad_OpensTheTreeUnlocksTwoSkillsAndCloses() {
        press(GamepadConstants.BUTTON_LS)
        assertTrue(tree.isOpen)
        assertTrue(frozen)
        assertEquals(HERO, tree.profile)
        assertEquals("Skill:feet", focused(), "the first skill that can be unlocked has the focus")

        press(GamepadConstants.BUTTON_A)
        assertEquals(1, rank("feet"))
        press(GamepadConstants.BUTTON_DPAD_DOWN)
        assertEquals("dash", tree.selected)
        press(GamepadConstants.BUTTON_A)
        assertEquals(1, rank("dash"))
        assertEquals(0, skills.progress(HERO).points)

        press(GamepadConstants.BUTTON_B)
        assertFalse(tree.isOpen)
        assertFalse(frozen)
    }

    @Test
    fun Gamepad_AssignsASkillToASlotThatSurvivesSaveAndLoad() {
        press(GamepadConstants.BUTTON_LS)
        press(GamepadConstants.BUTTON_A)
        press(GamepadConstants.BUTTON_DPAD_DOWN)
        press(GamepadConstants.BUTTON_A)
        press(GamepadConstants.BUTTON_DPAD_DOWN)
        assertEquals(SkillTreeWidget.ASSIGN, focused())
        press(GamepadConstants.BUTTON_A)
        assertEquals("Slot:skill.slot1", focused())
        press(GamepadConstants.BUTTON_B)
        assertTrue(tree.isOpen, "B leaves the slots first")
        assertEquals(SkillTreeWidget.ASSIGN, focused())

        press(GamepadConstants.BUTTON_A)
        press(GamepadConstants.BUTTON_DPAD_RIGHT)
        assertEquals("Slot:skill.slot2", focused())
        press(GamepadConstants.BUTTON_A)
        assertEquals("Skill:dash", focused())
        press(GamepadConstants.BUTTON_B)
        assertFalse(tree.isOpen)

        val save = SaveGame().also(skills::write)
        val loaded = SkillService().apply {
            define(SKILL_UI_SET)
            read(save)
        }
        val component = hero.getComponent<SkillsComponent>().orFail()
        assertEquals(mapOf("skill.slot2" to "dash"), component.slotSkills(loaded.progress(HERO)))
    }

    @Test
    fun Gamepad_TakesARankBackAndTheFocusReturnsToTheSkill() {
        press(GamepadConstants.BUTTON_LS)
        press(GamepadConstants.BUTTON_A)
        tree.screen.orFail().part(SkillTreeWidget.REFUND).element().requestFocus()
        frame()
        press(GamepadConstants.BUTTON_A)
        assertEquals(0, rank("feet"))
        assertEquals("Skill:feet", focused(), "Take back is disabled now and cannot keep the focus")
    }

    @Test
    fun Gamepad_ReachesTheOtherTreeAndEveryButton() {
        press(GamepadConstants.BUTTON_LS)
        press(GamepadConstants.BUTTON_DPAD_UP)
        press(GamepadConstants.BUTTON_DPAD_LEFT)
        assertEquals("Tab:body", focused())
        press(GamepadConstants.BUTTON_DPAD_RIGHT)
        assertEquals("Tab:mind", focused())
        press(GamepadConstants.BUTTON_A)
        assertEquals("mind", tree.tree)
        assertEquals("deep", tree.selected)
        press(GamepadConstants.BUTTON_DPAD_DOWN)
        assertEquals("Skill:deep", focused())
        press(GamepadConstants.BUTTON_DPAD_DOWN)
        assertEquals(SkillTreeWidget.CLOSE, focused(), "the only enabled button with nothing to unlock or take back")
        press(GamepadConstants.BUTTON_A)
        assertFalse(tree.isOpen)
    }
}
