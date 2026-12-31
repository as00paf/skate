package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.imgui.components.InspectorDrafts
import com.pafoid.skate.editor.project.DeleteFileConfirmation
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
    deleteConfirmation: DeleteObjectsConfirmation = DeleteObjectsConfirmation(),
    deleteFiles: DeleteFileConfirmation? = null,
    animationChoice: AnimationChoice = AnimationChoice(),
) {
    private var focusKept = false

    fun show(name: String) {
        if (name == KeyBindingsWindow.TEST_TAB) {
            windowRegistry.windows.filterIsInstance<KeyBindingsWindow>().firstOrNull()?.openTestTab()
            return
        }
        val window = windowRegistry.getWindow(name) ?: return
        if (focusKept) window.isOpen.set(true) else window.bringToFront()
    }

    fun keepFocus(block: () -> Unit) {
        val outer = focusKept
        focusKept = true
        try {
            block()
        } finally {
            focusKept = outer
        }
    }

    fun hide(name: String) {
        windowRegistry.getWindow(name)?.isOpen?.set(false)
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

    private var activateDefaultTabs = false

    private val closeTracker = WindowCloseTracker()

    private val errorDialog = ErrorDialog(eventSystem, stringManager)

    private val loadingScreen = LoadingScreen(eventSystem, stringManager)

    private val deleteDialog = DeleteObjectsDialog(stringManager, deleteConfirmation)

    private val addAnimationDialog = AddAnimationDialog(stringManager, animationChoice)

    private val deleteFileDialog = deleteFiles?.let { DeleteFileDialog(stringManager, it) }

    private val fractureGenerator = FractureGeneratorModal(stringManager)

    fun update() {
        val full = MaximizeSession.model?.fullEditorWindow
        windowRegistry.windows.forEach { window ->
            if (!window.isOpen.get()) return@forEach
            if (!MaximizeSession.drawsWhileMaximized(window, full)) return@forEach
            UiProbe.scope(window.name, window.title(stringManager)) { window.imgui() }
            UiProbe.scope(window.name, window.title(stringManager)) { WindowHeader.drawCornerOverlay(window) }
        }
        if (activateDefaultTabs) {
            activateDefaultTabs = false
            DefaultDockLayout.ACTIVE_TABS.mapNotNull { windowRegistry.getWindow(it) }.filter { it.isOpen.get() }
                .forEach { ImGui.setWindowFocus(it.title(stringManager)) }
        }
        closeTracker.update(windowRegistry.windows)
        InspectorDrafts.endFrame(ImGui.getFrameCount(), ImGui.isAnyItemActive())
        windowRegistry.menuBar.render()
        windowRegistry.statusBar.render()
        deleteDialog.render()
        deleteFileDialog?.render()
        addAnimationDialog.render()
        fractureGenerator.render()
        loadingScreen.render()
        errorDialog.render()
        EditorFocus.endFrame()
        ToolWindowStates.endFrame()
    }
}