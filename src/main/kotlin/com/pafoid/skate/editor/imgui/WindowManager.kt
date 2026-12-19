package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.imgui.components.InspectorDrafts
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.internal.ImGui.dockBuilderDockWindow
import imgui.type.ImInt

class WindowManager(
    private val stringManager: StringManager,
    private val windowRegistry: WindowRegistry,
    private val eventSystem: EventSystem,
) {
    fun init() {
        eventSystem.subscribe<WindowAction.Show> { event ->
            // Key Bindings › Test has its own target (Test Input).
            if (event.name == KeyBindingsWindow.TEST_TAB) {
                windowRegistry.windows.filterIsInstance<KeyBindingsWindow>().firstOrNull()?.openTestTab()
            } else {
                windowRegistry.getWindow(event.name)?.isOpen?.set(true)
            }
        }
        eventSystem.subscribe<WindowAction.Hide> { event -> windowRegistry.getWindow(event.name)?.isOpen?.set(false) }
        eventSystem.subscribe<WindowAction.ShowDefault> { windowRegistry.showDefaultWindows() }
        eventSystem.subscribe<WindowAction.HideAll> { windowRegistry.hideAllWindows() }
    }

    fun dockWindows(mainBodyId: ImInt, leftId: Int, rightId: Int, rightLowerId: Int, bottomId: Int) {
        windowRegistry.windows.forEach { window ->
            val dockId = when (DefaultDockLayout.zoneOf(window.name)) {
                DefaultDockLayout.Zone.LEFT -> leftId
                DefaultDockLayout.Zone.RIGHT -> rightId
                DefaultDockLayout.Zone.RIGHT_LOWER -> rightLowerId
                DefaultDockLayout.Zone.BOTTOM -> bottomId
                DefaultDockLayout.Zone.CENTER -> mainBodyId.get()
                null -> return@forEach
            }
            dockBuilderDockWindow(window.title(stringManager), dockId)
        }
        activateDefaultTabs = true
    }

    /** Set when the default layout was just built: bring [DefaultDockLayout.ACTIVE_TABS] to the front once. */
    private var activateDefaultTabs = false

    private val closeTracker = WindowCloseTracker()

    /** Failed user actions; drawn last so it sits above every window. */
    private val errorDialog = ErrorDialog(eventSystem, stringManager)

    /** Long operations; before the error dialog, so an error from a failed load shows on top. */
    private val loadingScreen = LoadingScreen(eventSystem, stringManager)

    private val deleteDialog = DeleteObjectsDialog(eventSystem, stringManager)

    private val fractureGenerator = FractureGeneratorModal(eventSystem, stringManager)

    fun update() {
        val full = MaximizeSession.model?.fullEditorWindow
        windowRegistry.windows.forEach { window ->
            if (!window.isOpen.get()) return@forEach
            if (!MaximizeSession.drawsWhileMaximized(window, full)) return@forEach
            UiProbe.scope(window.name, window.title(stringManager)) { window.imgui() }
            // A docked window's corner buttons are painted over its content.
            UiProbe.scope(window.name, window.title(stringManager)) { WindowHeader.drawCornerOverlay(window) }
        }
        if (activateDefaultTabs) {
            // After the windows' first begin of the new layout, so they exist in their dock nodes.
            activateDefaultTabs = false
            DefaultDockLayout.ACTIVE_TABS.mapNotNull { windowRegistry.getWindow(it) }.filter { it.isOpen.get() }
                .forEach { ImGui.setWindowFocus(it.title(stringManager)) }
        }
        closeTracker.update(windowRegistry.windows)
        InspectorDrafts.endFrame(eventSystem, ImGui.getFrameCount(), ImGui.isAnyItemActive())
        windowRegistry.menuBar.render()
        windowRegistry.statusBar.render()
        deleteDialog.render()
        fractureGenerator.render()
        loadingScreen.draw()
        errorDialog.render()
        EditorFocus.endFrame()
        ToolWindowStates.endFrame()
    }
}