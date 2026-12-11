package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class WindowAction(eventName: String) : Event(eventName) {
    data class Show(val name: String) : WindowAction("window.show")
    data class Hide(val name: String) : WindowAction("window.hide")
    object ShowDefault : WindowAction("window.showDefault")
    object ResetLayout : WindowAction("window.resetLayout")
    object HideAll : WindowAction("window.hideAll")

    object ToggleMaximizeFocused : WindowAction("window.toggleMaximizeFocused")

    object HelpForFocused : WindowAction("window.helpForFocused")

    object RestoreMaximized : WindowAction("window.restoreMaximized")

    data class ToggleToolWindow(val name: String) : WindowAction("window.toggleToolWindow")
}