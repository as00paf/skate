package com.pafoid.skate.editor

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.Screen
import com.pafoid.skate.engine.core.Window

class EditorScreen(private val window: Window, private val engine: Engine) : Screen {

    private val projectManager = ProjectManager(engine)

    private val editor = Editor(engine, projectManager)

    fun init() {
        editor.init(window)
        if (!startLoadingLastProject()) engine.eventSystem.publish(WindowAction.Show("window.project_wizard"))
    }

    /**
     * Opens the last project behind the loading screen (EDT-171): the frames keep drawing while it is read, and the
     * windows show once it is open. False when there is none to open; a failure shows the wizard, and the error.
     */
    fun startLoadingLastProject(): Boolean {
        // EDT-57: "Open the last project on startup" off starts on the project wizard.
        if (!editor.settingsManager.editorSettings.loadLastProjectOnStartup) return false
        editor.settingsManager.lastProjectFile() ?: return false
        var pending = true
        engine.eventSystem.subscribe<ProjectEvent.LoadLastProjectFinished> { event ->
            if (!pending) return@subscribe
            pending = false
            when {
                !event.opened -> engine.eventSystem.publish(WindowAction.Show("window.project_wizard"))
                !editor.imGuiLayer.restoreWindowState() -> engine.eventSystem.publish(WindowAction.ShowDefault)
            }
        }
        engine.eventSystem.publish(ProjectEvent.LoadLastProjectRequested)
        return true
    }

    override fun update(dt: Float) {
        editor.update(dt)
    }

    override fun destroy() {
        editor.destroy()
    }
}