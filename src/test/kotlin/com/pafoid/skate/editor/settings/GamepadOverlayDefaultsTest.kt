package com.pafoid.skate.editor.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GamepadOverlayDefaultsTest {
    @Test
    fun GamepadOverlay_DefaultsToVisibleAndSmall() {
        val settings = EditorSettings()
        assertTrue(settings.showGamepadOverlay)
        assertEquals(0.12f, settings.gamepadOverlaySize)
    }
}
