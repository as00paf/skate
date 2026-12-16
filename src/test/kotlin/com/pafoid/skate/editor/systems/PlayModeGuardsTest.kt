package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.ui.UiActions
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW

class PlayModeGuardsTest {
    private val actions = CharacterActions.register(UiNavigationActions.register(ActionMap()))
    private val cancel get() = actions.bindings(UiNavigationActions.CANCEL)
    private val defaultDeselect = EditorInputMappings().deselectAll.keyboardKey

    @Test
    fun DefaultDeselectKey_IsTheGameCancelKey() {
        assertTrue(cancel.any { it is ActionBinding.Key && it.key == defaultDeselect })
    }

    @Test
    fun Esc_DeselectsWhileEditing() {
        assertFalse(PlayModeGuards.deselectClaimedByGame(playing = false, deselectKey = defaultDeselect, gameBindings = cancel))
    }

    @Test
    fun Esc_BelongsToThePauseMenuInPlay() {
        assertTrue(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = defaultDeselect, gameBindings = cancel))
    }

    @Test
    fun ReboundDeselectKey_StillWorksInPlay() {
        assertFalse(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = GLFW.GLFW_KEY_BACKSPACE, gameBindings = cancel))
    }

    @Test
    fun GameRebindingCancelAwayFromEsc_GivesEscBackToDeselect() {
        actions.clearBindings(UiNavigationActions.CANCEL)
        actions.addBinding(UiNavigationActions.CANCEL, ActionBinding.Key(GLFW.GLFW_KEY_BACKSPACE))
        assertFalse(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = defaultDeselect, gameBindings = cancel))
        assertTrue(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = GLFW.GLFW_KEY_BACKSPACE, gameBindings = cancel))
    }

    @Test
    fun GamepadCancelBindings_DoNotClaimKeyboardKeys() {
        val padOnly = listOf(ActionBinding.GamepadButton(defaultDeselect))
        assertFalse(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = defaultDeselect, gameBindings = padOnly))
    }

    @Test
    fun EscOnThePauseActionAlone_StillBelongsToTheGameInPlay() {
        UiActions.bindDefaults(actions)
        actions.clearBindings(UiNavigationActions.CANCEL)
        actions.addBinding(UiNavigationActions.CANCEL, ActionBinding.Key(GLFW.GLFW_KEY_BACKSPACE))
        val game = cancel + actions.bindings(UiActions.PAUSE)
        assertTrue(PlayModeGuards.deselectClaimedByGame(playing = true, deselectKey = defaultDeselect, gameBindings = game))
        assertFalse(PlayModeGuards.deselectClaimedByGame(playing = false, deselectKey = defaultDeselect, gameBindings = game))
    }

    @Test
    fun SceneSaves_AreRefusedInPlayOnly() {
        assertTrue(PlayModeGuards.canSaveScene(playing = false))
        assertFalse(PlayModeGuards.canSaveScene(playing = true))
    }
}
