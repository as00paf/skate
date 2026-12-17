package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.UiActions
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Window › Key Bindings shows every built-in UI action, `ui.pause` included, under a translated name. */
class UiActionLabelsTest {
    private fun table(lang: String) = StringManager(mockk(relaxed = true), lang).apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }

    private val actions = ActionMap().also(UiActions::bindDefaults)
    private val uiActions = actions.definitions().filter { it.context == InputContext.UI }

    @Test
    fun EveryUiAction_HasAnEnglishAndFrenchLabel() {
        assertTrue(uiActions.any { it.id == UiActions.PAUSE })
        for (lang in listOf("en", "fr")) {
            val strings = table(lang)
            val missing = uiActions.map { it.displayKey }.filterNot(strings::hasString)
            assertTrue(missing.isEmpty(), "missing in $lang: $missing")
        }
    }

    @Test
    fun PauseAction_IsLabelledPause_WithEscAndStartDefaults() {
        val pause = actions.definition(UiActions.PAUSE)!!
        assertEquals("Pause", ActionBindingsModel.actionName(pause) { key -> table("en").takeIf { it.hasString(key) }?.getString(key) })
        assertEquals("Pause", ActionBindingsModel.actionName(pause) { key -> table("fr").takeIf { it.hasString(key) }?.getString(key) })
        assertEquals(
            listOf(ActionBinding.Key(Keys.ESCAPE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_START)),
            actions.bindings(UiActions.PAUSE),
        )
    }
}
