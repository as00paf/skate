package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputStateInspectorTest {
    @Test
    fun InputStateInspector_IsNotAddable() {
        assertFalse(ComponentRegistry.entry(InputStateComponent::class)?.addable == true)
        assertTrue(ComponentRegistry.entry(Transform::class)?.addable == true)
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
