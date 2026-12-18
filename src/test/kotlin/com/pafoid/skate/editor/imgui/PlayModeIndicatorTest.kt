package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.systems.PlayMode
import imgui.ImGui
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.File

class PlayModeIndicatorTest {

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @Test
    fun mode_FollowsTheEngineFlags() {
        assertEquals(PlayMode.EDIT, PlayModeIndicator.mode(playing = false, paused = false))
        assertEquals(PlayMode.EDIT, PlayModeIndicator.mode(playing = false, paused = true))
        assertEquals(PlayMode.PLAYING, PlayModeIndicator.mode(playing = true, paused = false))
        assertEquals(PlayMode.PAUSED, PlayModeIndicator.mode(playing = true, paused = true))
    }

    @Test
    fun banner_AndFrame_OnlyOutsideEditMode() {
        assertNull(PlayModeIndicator.bannerKey(PlayMode.EDIT))
        assertEquals("play_mode.banner.playing", PlayModeIndicator.bannerKey(PlayMode.PLAYING))
        assertEquals("play_mode.banner.paused", PlayModeIndicator.bannerKey(PlayMode.PAUSED))
        assertFalse(PlayModeIndicator.showsFrame(PlayMode.EDIT))
        assertTrue(PlayModeIndicator.showsFrame(PlayMode.PLAYING))
        assertTrue(PlayModeIndicator.showsFrame(PlayMode.PAUSED))
    }

    @Test
    fun bannerStrings_ExistInEnglishAndFrench() {
        val keys = PlayMode.entries.mapNotNull(PlayModeIndicator::bannerKey) + "play_mode.banner.tooltip"
        listOf("core.properties", "core_fr.properties").forEach { file ->
            val defined = File("src/main/resources/editor/strings/$file").readLines(Charsets.UTF_8)
                .filter { '=' in it && !it.startsWith("#") }
                .map { it.substringBefore('=').trim() }
                .toSet()
            assertEquals(emptyList<String>(), keys.filter { it !in defined }, file)
        }
    }

    @Test
    fun band_FullWidthWithoutCornerButtons() {
        assertEquals(PlayModeIndicator.Band(40f, 300f), PlayModeIndicator.band(10f, 40f, 300f, 200f, 4f, null, 0f, 8f))
    }

    @Test
    fun band_StopsBeforeTheCornerButtons_WhenTheTextFits() {
        // Buttons from x 250: 250 - 8 - 10 = 232 wide, enough for 200 + 2 * 4.
        assertEquals(PlayModeIndicator.Band(40f, 232f), PlayModeIndicator.band(10f, 40f, 300f, 200f, 4f, 250f, 60f, 8f))
    }

    @Test
    fun band_GoesUnderTheCornerButtons_WhenTheTextDoesNotFit() {
        assertEquals(PlayModeIndicator.Band(68f, 300f), PlayModeIndicator.band(10f, 40f, 300f, 230f, 4f, 250f, 60f, 8f))
    }

    @Test
    fun banner_TakesARowWhilePlaying_AndNothingInEditMode() {
        val requested = mutableListOf<String>()
        val strings = keyStrings(requested)
        var lineHeight = 0f
        val moved = PlayMode.entries.associateWith { mode ->
            var dy = 0f
            ImGuiTestHarness.windowFrame("##banner_probe", 0f, 0f, 400f, 300f) {
                lineHeight = ImGui.getTextLineHeight()
                val y = ImGui.getCursorScreenPosY()
                PlayModeIndicator.banner(strings, mode)
                dy = ImGui.getCursorScreenPosY() - y
            }
            dy to ImGui.getDrawData().totalVtxCount
        }
        val edit = moved.getValue(PlayMode.EDIT)
        assertEquals(0f, edit.first)
        assertTrue(moved.getValue(PlayMode.PLAYING).first >= lineHeight, "banner row height")
        assertTrue(moved.getValue(PlayMode.PLAYING).second > edit.second, "banner drawn")
        assertTrue(moved.getValue(PlayMode.PAUSED).second > edit.second, "paused banner drawn")
        assertTrue("play_mode.banner.playing" in requested && "play_mode.banner.paused" in requested)
    }

    @Test
    fun frame_DrawnAroundTheImageOnlyWhilePlaying() {
        val drawn = PlayMode.entries.associateWith { mode ->
            ImGuiTestHarness.windowFrame("##frame_probe", 0f, 0f, 400f, 300f) {
                PlayModeIndicator.drawFrame(mode, 10f, 10f, 200f, 100f)
            }
            ImGui.getDrawData().totalVtxCount
        }
        val edit = drawn.getValue(PlayMode.EDIT)
        assertTrue(drawn.getValue(PlayMode.PLAYING) > edit)
        assertTrue(drawn.getValue(PlayMode.PAUSED) > edit)
    }
}
