package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class WindowAction(eventName: String) : Event(eventName) {
    data class Show(val name: String) : WindowAction("window.show")
    data class Hide(val name: String) : WindowAction("window.hide")
    object ShowDefault : WindowAction("window.showDefault")
    object ResetLayout : WindowAction("window.resetLayout")
    object HideAll : WindowAction("window.hideAll")

    /** The maximize shortcut; maximizes or restores the focused tool window. */
    object ToggleMaximizeFocused : WindowAction("window.toggleMaximizeFocused")

    /** The Help shortcut (F1); opens the focused window's article. */
    object HelpForFocused : WindowAction("window.helpForFocused")

    /** Puts the layout back as it was before maximizing (Search Everywhere). */
    object RestoreMaximized : WindowAction("window.restoreMaximized")

    /** A tool window's side-bar button or shortcut: open it, bring it to the front, or close it. */
    data class ToggleToolWindow(val name: String) : WindowAction("window.toggleToolWindow")
}