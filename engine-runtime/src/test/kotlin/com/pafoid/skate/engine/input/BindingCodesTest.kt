package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BindingCodesTest {
    @Test
    fun BindingCodes_NameTheSourcesAsThePlayerTextsDo() {
        assertEquals("key.space", BindingCodes.of(ActionBinding.Key(Keys.SPACE)))
        assertEquals("mouse.left", BindingCodes.of(ActionBinding.MouseButton(MouseButtons.LEFT)))
        assertEquals("pad.a", BindingCodes.of(ActionBinding.GamepadButton(GamepadConstants.BUTTON_A)))
        assertEquals("axis.lt", BindingCodes.of(ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_TRIGGER)))
        assertEquals("axis.left_y.neg", BindingCodes.of(ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f)))
    }

    @Test
    fun BindingCodes_EverySourceReadsBack_NamedOrNot() {
        val sources = KEY_CODES.map { ActionBinding.Key(it) } +
            (0..9).map { ActionBinding.MouseButton(it) } +
            (0..20).map { ActionBinding.GamepadButton(it) } +
            (0..3).flatMap { listOf(ActionBinding.GamepadAxis(it), ActionBinding.GamepadAxis(it, -1f)) } +
            listOf(ActionBinding.GamepadAxis(4), ActionBinding.GamepadAxis(5), ActionBinding.GamepadAxis(7, -1f))

        sources.forEach { assertEquals(it, BindingCodes.parse(BindingCodes.of(it)), BindingCodes.of(it)) }
        assertEquals(sources.size, sources.map(BindingCodes::of).toSet().size, "each code names one source")
    }

    @Test
    fun BindingCodes_ParseIsForgivingOnCaseAndDirection_AndNullForAnythingElse() {
        assertEquals(ActionBinding.Key(Keys.SPACE), BindingCodes.parse(" Key.Space "))
        assertEquals(ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X), BindingCodes.parse("axis.left_x"))
        listOf("", "space", "key.", "key.nope", "key.9999", "pad.-1", "wheel.1").forEach {
            assertNull(BindingCodes.parse(it), it)
        }
    }
}
