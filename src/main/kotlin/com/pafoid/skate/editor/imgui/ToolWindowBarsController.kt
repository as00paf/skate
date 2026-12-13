package com.pafoid.skate.editor.imgui

/**
 * What the tool window bars do: toggles a window like IntelliJ (from a button or the window's shortcut), moves buttons
 * and re-docks their windows on the new side, and saves the placement on every change.
 */
class ToolWindowBarsController(
    private val windowOf: (String) -> EditorWindow?,
    load: () -> String?,
    private val save: (String) -> Unit,
    private val show: (String) -> Unit,
    /** Brings [window] to the front and focuses it, after its next `begin`. */
    private val focus: (String) -> Unit,
    private val docks: DefaultDockLayout.DockMemory = DefaultDockLayout.docks,
) {
    var bars: ToolWindowBars = ToolWindowBars.decode(load())
        private set

    fun state(window: String): ToolWindowState =
        ToolWindowStates.state(window, windowOf(window)?.isOpen?.get() == true)

    fun toggle(window: String, seen: ToolWindowState = state(window)) {
        val w = windowOf(window) ?: return
        when (ToolWindowBars.click(seen)) {
            ToolWindowClick.OPEN -> {
                show(window)
                focus(window)
            }
            ToolWindowClick.FOCUS -> focus(window)
            ToolWindowClick.CLOSE -> w.isOpen.set(false)
        }
    }

    fun move(window: String, section: BarSection, index: Int) {
        val changed = bars.move(window, section, index)
        if (changed) {
            val others = bars.windows(section) - window
            val target = docks.dockOfAny(others) ?: docks.dockOfAny(DefaultDockLayout.windowsIn(section.zone) - window)
            if (target != null) windowOf(window)?.dockRequest = target
        }
        save(bars.encode())
    }

    fun reset() {
        bars.reset()
    }

    fun encode(): String = bars.encode()
}
