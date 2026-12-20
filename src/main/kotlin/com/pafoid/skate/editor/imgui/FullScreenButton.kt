package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol

/** The Game Viewport's full-screen button, in its toolbar and over the full-screen view (which has no toolbar). */
object FullScreenButton {
    fun icon(on: Boolean): String = if (on) Icons.COMPRESS else Icons.EXPAND

    fun tooltipKey(on: Boolean): String =
        if (on) "tooltip.viewport_toolbar.full_screen_exit" else "tooltip.viewport_toolbar.full_screen_enter"

    const val EXIT_LABEL_KEY = "lbl.viewport_toolbar.full_screen_exit"

    /** The labelled way out shown over the full-screen view, which has no toolbar. */
    fun renderExit(stringManager: StringManager, eventSystem: EventSystem) {
        val label = ImGuiIds.stable(stringManager.getString(EXIT_LABEL_KEY), EXIT_LABEL_KEY)
        ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
        if (stringManager.tippedWith(ImGui.button(label), tooltipKey(true), EditorShortcuts.FULLSCREEN)) {
            eventSystem.publish(ViewportAction.ToggleFullScreen)
        }
        ImGui.popStyleColor()
    }

    /** Publishes the event F12 publishes, so full screen stays view state with no Undo entry. */
    fun render(stringManager: StringManager, eventSystem: EventSystem, on: Boolean, size: Float) {
        if (on) ImGui.pushStyleColor(ImGuiCol.Button, 0.2f, 0.6f, 0.2f, 1f)
        if (stringManager.tippedWith(ImGui.button(icon(on) + "##viewportFullScreen", size, size), tooltipKey(on), EditorShortcuts.FULLSCREEN)) {
            eventSystem.publish(ViewportAction.ToggleFullScreen)
        }
        if (on) ImGui.popStyleColor()
    }
}
