package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.ScriptUiTextInput
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiKeyboardState
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `UiTextInput` reads what the player typed and lets a script set a default, clipped like player input. */
class ScriptUiTextInputFacadeTest {

    private val go = GameObject("NameInput").apply {
        addComponent(Transform())
        addComponent(UIElementComponent())
        addComponent(UITextInputComponent(text = "Bob", maxLength = 4))
    }
    private val field get() = go.requireComponent<UITextInputComponent>()

    @Test
    fun Facade_ReadsTheText_AndClipsAWrite_WithoutCallingOnChanged() {
        var changed = false
        field.onChanged = { changed = true }
        val facade = ScriptEntityImpl(go).getComponent<ScriptUiTextInput>().orFail()
        assertEquals("Bob", facade.text)
        assertEquals(4, facade.maxLength)
        facade.text = "Robert"
        assertEquals("Robe", field.text)
        assertFalse(changed, "onChanged is for player edits")
    }

    @Test
    fun Facade_TellsWhetherTheKeyboardIsOpen() {
        val facade = ScriptEntityImpl(go).getComponent<ScriptUiTextInput>().orFail()
        assertFalse(facade.keyboardOpen)
        field.keyboard = UiKeyboardState()
        assertTrue(facade.keyboardOpen)
    }

    @Test
    fun AnEntityWithoutATextInput_HasNone() {
        val plain = GameObject("Plain").apply { addComponent(Transform()); addComponent(UIElementComponent()) }
        assertNull(ScriptEntityImpl(plain).component("UiTextInput"))
    }
}
