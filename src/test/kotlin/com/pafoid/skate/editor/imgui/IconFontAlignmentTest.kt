package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import imgui.ImGui
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
class IconFontAlignmentTest {

    @BeforeEach
    fun setup() {
        ImGuiTestHarness.open(themes = false)
        ImGui.newFrame()
    }

    @AfterEach
    fun teardown() {
        ImGui.endFrame()
        ImGuiTestHarness.close()
    }

    private val icons = listOf(Icons.PLUS, Icons.GEAR, Icons.CUBE, Icons.USER, Icons.CLOCK, Icons.STAR, Icons.FOLDER)

    @Test
    fun Icons_AllHaveTheFixedAdvance() {
        val font = ImGui.getFont()
        icons.forEach { icon ->
            val code = icon.codePointAt(0)
            assertEquals(ICON_ADVANCE, font.getCharAdvance(code), "advance of U+%04X".format(code))
        }
    }

    @Test
    fun LabelsAfterDifferentIcons_StartAtTheSameX() {
        val widths = icons.map { ImGui.calcTextSize("$it  Name").x }.toSet()
        assertEquals(1, widths.size, "label widths: $widths")
    }

    @Test
    fun Icons_AreMovedDownToTheTextCentre() {
        val font = ImGui.getFont()
        val icon = font.findGlyph(Icons.FOLDER.codePointAt(0))
        val letter = font.findGlyph('P'.code)
        val iconCentre = (icon.y0 + icon.y1) / 2f
        val capCentre = (letter.y0 + letter.y1) / 2f
        assertTrue(kotlin.math.abs(iconCentre - capCentre) <= 1f, "icon centre $iconCentre, cap centre $capCentre")
    }

    @Test
    fun TextGlyphs_KeepTheirOwnAdvance() {
        val font = ImGui.getFont()
        assertTrue(font.getCharAdvance('i'.code) < ICON_ADVANCE)
    }
}
