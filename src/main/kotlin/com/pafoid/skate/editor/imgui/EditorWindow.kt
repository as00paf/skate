package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean

abstract class EditorWindow(
    val name: String,
    val isDefault: Boolean = false,
    val isOpen: ImBoolean = ImBoolean(false)
) {
    abstract fun imgui()

    /**
     * Called once when the window goes from open to closed by any path (title-bar X, View > Windows, Hide All, code).
     */
    open fun onClosed() {}

    open val icon: String? = null

    open val relatedWindows: List<String> = emptyList()

    val helpId: String get() = helpIdOf(name)

    fun openHelp() = HelpRouter.open(helpId)

    internal var resetPositionRequested = false

    internal var dockRequest: Int? = null

    internal var hasTitleBar: Boolean = true
    internal var hasCloseButton: Boolean = true

    internal var lastTitle: String? = null

    internal var cornerOverlay: WindowHeader.CornerOverlay? = null

    open val isDialog: Boolean get() = false

    open val canMaximize: Boolean get() = MaximizeSession.canMaximize(this)

    /**
     * Window title: the [icon], then translated text (of [textKey], [name] by default) with [name] as its stable ImGui
     * ID, so docking, imgui.ini and the open state survive a language change.
     */
    fun title(strings: StringManager, prefix: String = "", textKey: String = name, id: String = name): String =
        ImGuiIds.stable(prefix + (icon?.let { "$it " } ?: "") + strings.getString(textKey) + titleBadge(), id)

    /** Text appended to the title (a count on the tab, visible while the window is behind another). */
    protected open fun titleBadge(): String = ""

    /** RGB that tints the window's dock tab, or null for the theme's tab colours. */
    protected open fun tabTint(): FloatArray? = null

    /**
     * The standard `begin`: the title with its icon and the tab / title-bar right-click menu (Help, Close, Reset
     * position).
     */
    protected fun beginWindow(strings: StringManager, flags: Int = 0, closable: Boolean = true): Boolean {
        // Maximized over the whole editor, the window is drawn in a host over the dock space under its own ID, so its
        // dock slot and the saved layout are not touched.
        val host = MaximizeSession.fullEditorArea(name)
        var windowFlags = flags
        val title = if (host != null) {
            ImGui.setNextWindowPos(host.x, host.y, ImGuiCond.Always)
            ImGui.setNextWindowSize(host.width, host.height, ImGuiCond.Always)
            windowFlags = windowFlags or HOST_FLAGS
            title(strings, id = name + MaximizeSession.HOST_ID_SUFFIX)
        } else {
            if (resetPositionRequested) {
                resetPositionRequested = false
                DefaultDockLayout.docks.resetTarget(name)?.let { ImGui.setNextWindowDockID(it) }
            }
            dockRequest?.let {
                dockRequest = null
                ImGui.setNextWindowDockID(it)
            }
            title(strings)
        }
        hasTitleBar = windowFlags and ImGuiWindowFlags.NoTitleBar == 0
        hasCloseButton = closable
        lastTitle = title
        val tint = tabTint()
        if (tint != null) for (col in TAB_COLORS) ImGui.pushStyleColor(col, tint[0], tint[1], tint[2], 1f)
        val visible = if (closable) ImGui.begin(title, isOpen, windowFlags) else ImGui.begin(title, windowFlags)
        if (tint != null) ImGui.popStyleColor(TAB_COLORS.size)
        if (visible) UiProbe.window(name)
        if (!isDialog && host == null) DefaultDockLayout.docks.record(name, ImGui.getWindowDockID())
        // A window with a horizontal scrollbar can reach its overflow: only the others report it.
        if (windowFlags and ImGuiWindowFlags.HorizontalScrollbar == 0) InspectorLayout.windowProbe?.invoke(name, ImGui.getScrollMaxX())
        val focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)
        ToolWindowStates.report(name, visible, focused) // The side-bar buttons' look and click
        if (focused) lastFocused = name // F1's target
        if (canMaximize) {
            if (focused) MaximizeSession.focused = name
            // Right after `begin` the last item is the tab (docked) or the title bar (the host): double-click toggles.
            // A floating window's title bar keeps ImGui's own double-click (collapse).
            val onTab = host != null || ImGui.isWindowDocked()
            if (onTab && ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) {
                MaximizeSession.request(name)
            }
        }
        WindowHeader.tabMenu(strings, this)
        return visible
    }

    protected fun header(strings: StringManager, tools: (() -> Unit)? = null) = WindowHeader.render(strings, this, tools)

    companion object {
        /** The last window that had focus (any standard window or dialog): the Help shortcut's target. */
        @Volatile
        var lastFocused: String? = null

        fun helpIdOf(windowName: String): String = windowName.removePrefix("window.")

        private val TAB_COLORS = intArrayOf(
            ImGuiCol.Tab, ImGuiCol.TabHovered, ImGuiCol.TabActive, ImGuiCol.TabUnfocused, ImGuiCol.TabUnfocusedActive,
        )

        const val HOST_FLAGS = ImGuiWindowFlags.NoDocking or ImGuiWindowFlags.NoMove or ImGuiWindowFlags.NoResize or
            ImGuiWindowFlags.NoCollapse or ImGuiWindowFlags.NoSavedSettings
    }
}
