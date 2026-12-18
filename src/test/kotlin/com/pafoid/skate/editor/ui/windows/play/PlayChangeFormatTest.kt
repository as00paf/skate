package com.pafoid.skate.editor.ui.windows.play

import com.pafoid.skate.editor.commands.objects.ComponentValues
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayChangeFormatTest {
    @Test
    fun PlayChangeFormat_ShowsShortReadableValues() {
        assertEquals("1.500", PlayChangeFormat.text(1.5f))
        assertEquals("1.000, 0.000, -2.250", PlayChangeFormat.text(Vector3f(1f, 0f, -2.25f)))
        assertEquals("0.8", PlayChangeFormat.text("0.8"))
        assertEquals("true", PlayChangeFormat.text(true))
        assertEquals("-", PlayChangeFormat.text(null))
        val long = PlayChangeFormat.text(ComponentValues.Structure("x".repeat(200)))
        assertEquals(PlayChangeFormat.MAX_LENGTH, long.length)
    }
}
