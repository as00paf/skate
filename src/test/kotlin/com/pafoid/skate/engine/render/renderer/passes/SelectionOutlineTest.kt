package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.editor.settings.SelectionOutlineSettings
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SelectionOutlineTest {
    @AfterEach
    fun reset() = SelectionOutline.configure(SelectionOutline.DEFAULT_WIDTH, 1f, 0.6f, 0.1f)

    @Test
    fun SelectionOutline_ConfigureClampsWidthAndColor() {
        SelectionOutline.configure(5f, 2f, -1f, 0.5f)
        assertEquals(SelectionOutline.MAX_WIDTH, SelectionOutline.width)
        assertEquals(1f, SelectionOutline.color.x)
        assertEquals(0f, SelectionOutline.color.y)
        assertEquals(0.5f, SelectionOutline.color.z)
    }

    @Test
    fun SelectionOutline_ZeroWidthDisablesOutline() {
        assertTrue(SelectionOutline.enabled)
        SelectionOutline.configure(0f, 1f, 1f, 1f)
        assertFalse(SelectionOutline.enabled)
    }

    @Test
    fun SelectionOutline_SettingsSanitizeHandEditedValues() {
        val s = SelectionOutlineSettings(width = Float.NaN, color = listOf(1f)).sanitized()
        assertEquals(SelectionOutlineSettings.DEFAULT_WIDTH, s.width)
        assertEquals(SelectionOutlineSettings.DEFAULT_COLOR, s.color)
    }
}
