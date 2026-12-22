package com.pafoid.skate.editor.ui.actions

class RecordingWindows : WindowControls {
    val shown = mutableListOf<String>()
    val hidden = mutableListOf<String>()

    val calls = mutableListOf<String>()

    override fun show(name: String) {
        shown += name
    }

    override fun hide(name: String) {
        hidden += name
    }

    override fun showDefault() {
        calls += "showDefault"
    }

    override fun hideAll() {
        calls += "hideAll"
    }

    override fun resetLayout() {
        calls += "resetLayout"
    }

    override fun toggleMaximizeFocused() {
        calls += "toggleMaximizeFocused"
    }

    override fun restoreMaximized() {
        calls += "restoreMaximized"
    }

    override fun helpForFocused() {
        calls += "helpForFocused"
    }

    override fun toggleToolWindow(name: String) {
        calls += "toggleToolWindow:$name"
    }

    override fun toggleFullScreen() {
        calls += "toggleFullScreen"
    }

    companion object {
        fun install(): RecordingWindows = RecordingWindows().also { EditorViews.windows = it }
    }
}
