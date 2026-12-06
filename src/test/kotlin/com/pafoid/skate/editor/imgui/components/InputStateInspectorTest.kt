package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.CODE_ONLY_COMPONENT_TYPES
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputStateInspectorTest {
    @Test
    fun InputStateInspector_IsNotAddable() {
        assertFalse(ComponentType.INPUT_STATE.addable)
        assertTrue(ComponentType.TRANSFORM.addable)
        assertEquals(emptyList<ComponentType>(), ComponentType.entries.filter { it.addable }.filter { it in CODE_ONLY_COMPONENT_TYPES })
    }

    @Test
    fun InputStateInspector_FormatsLiveValues() {
        val c = InputStateComponent()
        assertEquals("-", InputStateReadout.buttons(c, "-"))
        c.sprintPressed = true
        c.jumpPressed = true
        assertEquals("sprint jump(pressed)", InputStateReadout.buttons(c, "-"))
        c.jumpHeld = true
        assertEquals("sprint jump", InputStateReadout.buttons(c, "-"))
        assertEquals("0.50, -1.00", InputStateReadout.vector(0.5f, -1f))
        val a = ActionValue().also { it.set(true, true, false, 1f) }
        assertEquals("down pressed 1.00", InputStateReadout.action(a))
        assertEquals("0.00", InputStateReadout.action(ActionValue()))
    }
}
