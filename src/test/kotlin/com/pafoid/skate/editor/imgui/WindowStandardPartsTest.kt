package com.pafoid.skate.editor.imgui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowStandardPartsTest {

    private class TestWindow(name: String) : EditorWindow(name) {
        override fun imgui() {}
    }

    @Test
    fun TabMenu_WindowsGetResetPosition_DialogsDoNot() {
        assertEquals(listOf(TabMenuItem.HELP, TabMenuItem.RESET_POSITION, TabMenuItem.CLOSE), TabMenuItem.forWindow(isDialog = false))
        assertEquals(listOf(TabMenuItem.HELP, TabMenuItem.CLOSE), TabMenuItem.forWindow(isDialog = true))
    }

    @Test
    fun TabMenu_MaximizeItemsComeFirst_RestoreWhileMaximized() {
        assertEquals(
            listOf(TabMenuItem.MAXIMIZE, TabMenuItem.MAXIMIZE_OVER_VIEWPORT, TabMenuItem.HELP, TabMenuItem.RESET_POSITION, TabMenuItem.CLOSE),
            TabMenuItem.forWindow(isDialog = false, canMaximize = true),
        )
        assertEquals(
            listOf(TabMenuItem.RESTORE, TabMenuItem.HELP, TabMenuItem.CLOSE),
            TabMenuItem.forWindow(isDialog = false, canMaximize = true, maximized = true),
        )
        assertEquals(listOf(TabMenuItem.HELP, TabMenuItem.CLOSE), TabMenuItem.forWindow(isDialog = true, canMaximize = true))
    }

    @Test
    fun TabMenu_MaximizeItemsQueueRequests() {
        try {
            MaximizeSession.defaultMode = { MaximizeMode.FULL_EDITOR }
            val window = TestWindow("window.script_editor")
            WindowHeader.run(TabMenuItem.MAXIMIZE, window)
            WindowHeader.run(TabMenuItem.MAXIMIZE_OVER_VIEWPORT, window)
            WindowHeader.run(TabMenuItem.RESTORE, window)
            assertEquals(
                listOf(
                    MaximizeSession.Request("window.script_editor", MaximizeMode.FULL_EDITOR),
                    MaximizeSession.Request("window.script_editor", MaximizeMode.OVER_VIEWPORT),
                    MaximizeSession.Request(null, null),
                ),
                MaximizeSession.drain(),
            )
        } finally {
            MaximizeSession.reset()
        }
    }

    @Test
    fun TabMenu_ItemsActOnTheWindow() {
        val window = TestWindow("window.console").also { it.isOpen.set(true) }
        WindowHeader.run(TabMenuItem.RESET_POSITION, window)
        assertTrue(window.resetPositionRequested)
        WindowHeader.run(TabMenuItem.CLOSE, window)
        assertFalse(window.isOpen.get())
    }

    @Test
    fun Help_IdComesFromTheWindowName() {
        assertEquals("console", TestWindow("window.console").helpId)
        assertEquals("game_viewport", EditorWindow.helpIdOf("window.game_viewport"))
    }

    @Test
    fun Footer_OrderIsSecondaryCancelApplyMain() {
        val ok = FooterButton("btn.ok", FooterButton.Role.PRIMARY)
        val cancel = FooterButton("btn.cancel", FooterButton.Role.CANCEL)
        val apply = FooterButton("btn.apply", FooterButton.Role.APPLY)
        val copy = FooterButton("error.dialog.copy", FooterButton.Role.SECONDARY, closes = false)
        assertEquals(listOf(copy, cancel, apply, ok), DialogFooter.order(listOf(ok, apply, cancel, copy)))
    }

    @Test
    fun Footer_EscapeRunsCancelOrTheOnlyClosingButton() {
        val cancel = FooterButton("btn.cancel", FooterButton.Role.CANCEL)
        val ok = FooterButton("btn.ok", FooterButton.Role.PRIMARY)
        val copy = FooterButton("error.dialog.copy", FooterButton.Role.SECONDARY, closes = false)
        assertSame(cancel, DialogFooter.escapeTarget(listOf(ok, cancel)))
        assertSame(ok, DialogFooter.escapeTarget(listOf(copy, ok)))
        assertNull(DialogFooter.escapeTarget(listOf(ok, FooterButton("btn.apply", FooterButton.Role.APPLY))))
    }

    @Test
    fun Footer_CloseButtonRunsTheEscapeTarget_NoneWhenNothingCancels() {
        val cancel = FooterButton("btn.cancel", FooterButton.Role.CANCEL)
        val ok = FooterButton("btn.ok", FooterButton.Role.PRIMARY)
        assertSame(cancel, DialogFooter.closeTarget(listOf(ok, cancel)))
        assertSame(ok, DialogFooter.closeTarget(listOf(ok)))
        // The loading screen: no buttons, no X.
        assertNull(DialogFooter.closeTarget(emptyList()))
        assertNull(DialogFooter.closeTarget(listOf(ok, FooterButton("btn.apply", FooterButton.Role.APPLY))))
        assertNull(DialogFooter.closeTarget(listOf(FooterButton("btn.cancel", FooterButton.Role.CANCEL, enabled = false), ok)))
    }

    @Test
    fun Footer_EnterRunsTheEnabledMainAction() {
        val delete = FooterButton("btn.delete", FooterButton.Role.DANGER)
        val cancel = FooterButton("btn.cancel", FooterButton.Role.CANCEL)
        assertSame(delete, DialogFooter.enterTarget(listOf(cancel, delete)))
        assertNull(DialogFooter.enterTarget(listOf(cancel, FooterButton("btn.ok", FooterButton.Role.PRIMARY, enabled = false))))
        assertNull(DialogFooter.enterTarget(listOf(cancel)))
    }

    @Test
    fun ResetPosition_DocksWithAWindowOfTheSameZone() {
        val docks = DefaultDockLayout.DockMemory()
        docks.record("window.console", 11)
        docks.record("window.profiler", 11)
        docks.record("window.properties", 22)
        docks.record("window.console", 0)
        assertEquals(11, docks.resetTarget("window.console"))
        assertEquals(null, docks.resetTarget("window.project_settings"))
    }

    @Test
    fun ResetPosition_FallsBackToTheWindowsFirstDock() {
        val docks = DefaultDockLayout.DockMemory()
        docks.record("window.hierarchy", 5)
        docks.record("window.hierarchy", 0)
        assertEquals(5, docks.resetTarget("window.hierarchy"))
    }

    @Test
    fun DefaultLayout_HasNoStaleWindows() {
        assertNull(DefaultDockLayout.zoneOf("window.environment"))
        assertNull(DefaultDockLayout.zoneOf("window.physics_tuner"))
    }

    @Test
    fun Footer_HeightIsSpacingSeparatorSpacingAndOneButtonRow() {
        // 26 (button row with spacing) + 4 × 4 (item spacings) + 1 (separator) = 43.
        assertEquals(43f, DialogFooter.height(frameHeightWithSpacing = 26f, itemSpacingY = 4f))
    }
}
