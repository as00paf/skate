package com.pafoid.skate.editor.imgui

@kotlinx.serialization.Serializable
enum class MaximizeMode(val labelKey: String) {
    FULL_EDITOR("settings.editor.interface.maximize_mode.full_editor"),

    OVER_VIEWPORT("settings.editor.interface.maximize_mode.over_viewport"),
}

interface MaximizeLayout {
    fun snapshot(): String

    fun reload(snapshot: String)

    fun dockOverViewport(window: String)

    fun focus(window: String)
}

class WindowMaximize(private val layout: MaximizeLayout) {

    sealed interface State {
        data object None : State
        data class Full(val window: String) : State
        data class OverViewport(val window: String, val snapshot: String) : State
    }

    var state: State = State.None
        private set

    val window: String?
        get() = when (val s = state) {
            State.None -> null
            is State.Full -> s.window
            is State.OverViewport -> s.window
        }

    val mode: MaximizeMode?
        get() = when (state) {
            State.None -> null
            is State.Full -> MaximizeMode.FULL_EDITOR
            is State.OverViewport -> MaximizeMode.OVER_VIEWPORT
        }

    val fullEditorWindow: String? get() = (state as? State.Full)?.window

    val holdsSnapshot: Boolean get() = state is State.OverViewport

    fun isMaximized(window: String): Boolean = this.window == window

    fun toggle(window: String, mode: MaximizeMode) {
        if (this.window == window) {
            restore()
            return
        }
        val previous = (state as? State.OverViewport)?.snapshot
        restore(focusWindow = false)
        state = when (mode) {
            MaximizeMode.FULL_EDITOR -> State.Full(window)
            MaximizeMode.OVER_VIEWPORT -> {
                val snapshot = previous ?: layout.snapshot()
                layout.dockOverViewport(window)
                State.OverViewport(window, snapshot)
            }
        }
        layout.focus(window)
    }

    fun restore() = restore(focusWindow = true)

    private fun restore(focusWindow: Boolean) {
        val s = state
        state = State.None
        when (s) {
            State.None -> {}
            is State.Full -> if (focusWindow) layout.focus(s.window)
            is State.OverViewport -> layout.reload(s.snapshot)
        }
    }

    fun onPlay(viewportWindow: String) {
        when (state) {
            State.None -> {}
            is State.Full -> restore()
            is State.OverViewport -> layout.focus(viewportWindow)
        }
    }

    fun onWindowClosed(window: String) {
        if (this.window == window) restore(focusWindow = false)
    }

    fun onWindowShown(window: String) {
        if (fullEditorWindow != null && fullEditorWindow != window) restore(focusWindow = false)
    }

    fun onResetLayout() {
        state = State.None
    }

    fun onExit(): String? = (state as? State.OverViewport)?.snapshot.also { state = State.None }
}
