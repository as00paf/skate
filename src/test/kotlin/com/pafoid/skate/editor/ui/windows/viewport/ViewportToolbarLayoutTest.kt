package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.FullScreenButton
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.systems.PlayMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Properties

class ViewportToolbarLayoutTest {
    private val gizmos = listOf(
        ToolbarButton.SELECT, ToolbarButton.TRANSLATE, ToolbarButton.ROTATE, ToolbarButton.SCALE,
        ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP, ToolbarButton.MEASURE,
    )

    @Test
    fun ToolbarLayout_EveryButtonAppearsOnce() {
        val all = ViewportToolbarLayout.GROUPS.flatten()
        assertEquals(ToolbarButton.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun ToolbarLayout_GizmosAreGrayedOutNotHiddenInPlay() {
        assertEquals(gizmos.toSet(), ViewportToolbarLayout.GIZMOS)
        gizmos.forEach {
            assertTrue(ViewportToolbarLayout.isEnabled(it, PlayMode.EDIT, canReset = false), "$it in Edit")
            assertFalse(ViewportToolbarLayout.isEnabled(it, PlayMode.PLAYING, canReset = true), "$it in Play")
            assertFalse(ViewportToolbarLayout.isEnabled(it, PlayMode.PAUSED, canReset = true), "$it in Pause")
        }
    }

    @Test
    fun ToolbarLayout_StopAndResetOnlyOutsideEdit() {
        assertFalse(ViewportToolbarLayout.isEnabled(ToolbarButton.STOP, PlayMode.EDIT, false))
        assertTrue(ViewportToolbarLayout.isEnabled(ToolbarButton.STOP, PlayMode.PLAYING, true))
        assertTrue(ViewportToolbarLayout.isEnabled(ToolbarButton.STOP, PlayMode.PAUSED, true))
        assertFalse(ViewportToolbarLayout.isEnabled(ToolbarButton.RESET, PlayMode.EDIT, false))
        assertTrue(ViewportToolbarLayout.isEnabled(ToolbarButton.RESET, PlayMode.PAUSED, true))
    }

    @Test
    fun ToolbarLayout_PlayPauseAndUtilitiesAlwaysEnabled() {
        PlayMode.entries.forEach { mode ->
            listOf(
                ToolbarButton.PLAY_PAUSE, ToolbarButton.RECORD_INPUT, ToolbarButton.PHYSICS_DEBUG,
                ToolbarButton.IK_DEBUG, ToolbarButton.NAVIGATION_DEBUG, ToolbarButton.GAME_UI, ToolbarButton.SCREENSHOT,
                ToolbarButton.FULL_SCREEN, ToolbarButton.HELP,
            ).forEach {
                assertTrue(ViewportToolbarLayout.isEnabled(it, mode, canReset = false), "$it in $mode")
            }
        }
    }

    @Test
    fun ToolbarLayout_PlayPauseShowsPauseOnlyWhilePlaying() {
        assertFalse(ViewportToolbarLayout.showsPause(PlayMode.EDIT))
        assertTrue(ViewportToolbarLayout.showsPause(PlayMode.PLAYING))
        assertFalse(ViewportToolbarLayout.showsPause(PlayMode.PAUSED))
    }

    @Test
    fun ToolbarLayout_HelpIsTheLastButton() {
        assertEquals(ToolbarButton.HELP, ViewportToolbarLayout.GROUPS.flatten().last())
    }

    @Test
    fun ToolbarLayout_SpaceAndSnapSitJustBeforeHelp() {
        val all = ViewportToolbarLayout.GROUPS.flatten()
        assertEquals(listOf(ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP, ToolbarButton.HELP), all.takeLast(3))
        assertEquals(listOf(ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP), ViewportToolbarLayout.GROUPS[ViewportToolbarLayout.GROUPS.size - 2])
    }

    @Test
    fun ToolbarLayout_OrderMatchesEdt78() {
        assertEquals(
            listOf(
                ToolbarButton.SELECT, ToolbarButton.TRANSLATE, ToolbarButton.ROTATE, ToolbarButton.SCALE, ToolbarButton.MEASURE,
                ToolbarButton.PLAY_PAUSE, ToolbarButton.STOP, ToolbarButton.RECORD_INPUT,
                ToolbarButton.REPLAY, ToolbarButton.EXPORT_REPLAY,
                ToolbarButton.RESET, ToolbarButton.PHYSICS_DEBUG, ToolbarButton.IK_DEBUG, ToolbarButton.NAVIGATION_DEBUG, ToolbarButton.GAME_UI, ToolbarButton.SCREENSHOT, ToolbarButton.FULL_SCREEN,
                ToolbarButton.ASPECT,
                ToolbarButton.GIZMO_SPACE, ToolbarButton.SNAP,
                ToolbarButton.HELP,
            ),
            ViewportToolbarLayout.GROUPS.flatten(),
        )
    }

    @Test
    fun AspectProbe_SaysThePresetOrProjectAndTheNotch() {
        assertEquals("project", ViewportToolbarLayout.aspectProbeValue(ViewportAspect()))
        val phone = ViewportAspect(AspectPreset.PHONE_9_19_5, simulateSafeArea = true)
        assertEquals("9:19.5+safe", ViewportToolbarLayout.aspectProbeValue(phone))
        assertEquals("32:9", ViewportToolbarLayout.aspectProbeValue(ViewportAspect(AspectPreset.SUPERWIDE_32_9)))
    }

    @Test
    fun ToolbarWidth_CountsEachSlotsOwnWidth() {
        val groups = listOf(listOf(ToolbarButton.SELECT, ToolbarButton.SNAP), listOf(ToolbarButton.HELP))
        val width = ViewportToolbarLayout.totalWidth(groups, buttonSpacing = 4f, separatorWidth = 10f) {
            if (it == ToolbarButton.SNAP) 50f else 30f
        }
        // 30 + 50 + 30 buttons, one spacing inside the first group, one separator between the groups.
        assertEquals(30f + 50f + 30f + 4f + 10f, width)
    }

    @Test
    fun ToolbarWidth_FullLayoutFitsWiderTextButtons() {
        val square = ViewportToolbarLayout.totalWidth(ViewportToolbarLayout.GROUPS, 4f, 10f) { 30f }
        val wide = ViewportToolbarLayout.totalWidth(ViewportToolbarLayout.GROUPS, 4f, 10f) {
            if (it == ToolbarButton.GIZMO_SPACE || it == ToolbarButton.SNAP) 60f else 30f
        }
        assertEquals(square + 60f, wide)
    }

    @Test
    fun FullScreen_ShowsWhetherItIsOn() {
        assertEquals(Icons.EXPAND, FullScreenButton.icon(on = false))
        assertEquals(Icons.COMPRESS, FullScreenButton.icon(on = true))
        assertEquals("tooltip.viewport_toolbar.full_screen_enter", FullScreenButton.tooltipKey(on = false))
        assertEquals("tooltip.viewport_toolbar.full_screen_exit", FullScreenButton.tooltipKey(on = true))
    }

    @Test
    fun FullScreen_TooltipsAreTranslated() {
        listOf("core.properties", "core_fr.properties").forEach { file ->
            val strings = Properties().apply { ViewportToolbarLayoutTest::class.java.getResourceAsStream("/editor/strings/$file")!!.reader(Charsets.UTF_8).use { load(it) } }
            listOf(false, true).forEach { on ->
                assertTrue(!strings.getProperty(FullScreenButton.tooltipKey(on)).isNullOrBlank(), "${FullScreenButton.tooltipKey(on)} in $file")
            }
        }
    }

    @Test
    fun ProbeKeys_AreStableAndUnique() {
        assertEquals("toolbar.play_pause", ViewportToolbarLayout.probeKey(ToolbarButton.PLAY_PAUSE))
        val keys = ToolbarButton.entries.map(ViewportToolbarLayout::probeKey)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun ProbeValue_SaysWhatAButtonShows() {
        val play = ToolbarButton.PLAY_PAUSE
        assertEquals("play", ViewportToolbarLayout.probeValue(play, PlayMode.EDIT, false, null))
        assertEquals("pause", ViewportToolbarLayout.probeValue(play, PlayMode.PLAYING, false, null))
        assertEquals("resume", ViewportToolbarLayout.probeValue(play, PlayMode.PAUSED, false, null))
        assertEquals("local", ViewportToolbarLayout.probeValue(ToolbarButton.GIZMO_SPACE, PlayMode.EDIT, true, null))
        assertEquals("world", ViewportToolbarLayout.probeValue(ToolbarButton.GIZMO_SPACE, PlayMode.EDIT, false, null))
        assertEquals("on", ViewportToolbarLayout.probeValue(ToolbarButton.SNAP, PlayMode.EDIT, false, true))
        assertEquals("off", ViewportToolbarLayout.probeValue(ToolbarButton.SNAP, PlayMode.EDIT, false, false))
        assertEquals(null, ViewportToolbarLayout.probeValue(ToolbarButton.SCREENSHOT, PlayMode.EDIT, false, null))
    }
}
