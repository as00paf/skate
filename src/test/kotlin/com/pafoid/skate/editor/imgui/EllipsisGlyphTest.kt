package com.pafoid.skate.editor.imgui

import imgui.ImGui
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class EllipsisGlyphTest {
    @Test
    fun EditorFont_DrawsEllipsisNotQuestionMark() = ImGuiTestHarness.use(themes = false) {
        ImGui.newFrame()
        val font = ImGui.getFont()
        val ellipsis = font.findGlyph('…'.code)
        val question = font.findGlyph('?'.code)
        assertNotEquals(question.u0, ellipsis.u0)
        ImGui.render()
    }
}
