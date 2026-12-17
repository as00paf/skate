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

    /** [launch]: the project, scene and Play from the command line (EditorLaunch); otherwise the last project opens. */
    fun init(launch: EditorLaunch = EditorLaunch.NONE) {
        editor.init(window)
        script = launch.script
        if (startLaunchProject(launch)) return
        if (startLoadingLastProject()) return
        engine.eventSystem.publish(WindowAction.Show("window.project_wizard"))
        startScript()
    }

    /** The launch's UI script, started once the start-up project has opened (or failed to). */
    private var script: String? = null

    private fun startScript() {
        val path = script ?: return
        script = null
        editor.imGuiLayer.runScript(path)
    }

    private fun startLaunchProject(launch: EditorLaunch): Boolean {
        if (launch.isEmpty && launch.ignored.isEmpty()) return false
        val startup = EditorLaunchStartup(
            engine.eventSystem, editor.settingsManager, engine.sceneManager, editor.undoRedoManager, engine.logger,
            playInput = { timeline, onStarted -> editor.playModeHandler.playInputAtNextPlay(timeline, onStarted) },
        )
        return startup.start(launch) { opened -> showWindowsAfterStartupLoad(opened) }
    }

    /**
     * Opens the last project behind the loading screen: the frames keep drawing while it is read, and the windows show
     * once it is open.
     */
    fun startLoadingLastProject(): Boolean {
        // "Open the last project on startup" off starts on the project wizard.
        if (!editor.settingsManager.editorSettings.loadLastProjectOnStartup) return false
        editor.settingsManager.lastProjectFile() ?: return false
        var pending = true
        engine.eventSystem.subscribe<ProjectEvent.LoadLastProjectFinished> { event ->
            if (!pending) return@subscribe
            pending = false
            showWindowsAfterStartupLoad(event.opened)
        }
        engine.eventSystem.publish(ProjectEvent.LoadLastProjectRequested)
        return true
    }

    private fun showWindowsAfterStartupLoad(opened: Boolean) {
        when {
            !opened -> engine.eventSystem.publish(WindowAction.Show("window.project_wizard"))
            !editor.imGuiLayer.restoreWindowState() -> engine.eventSystem.publish(WindowAction.ShowDefault)
        }
        startScript()
    }

    override fun update(dt: Float) {
        editor.update(dt)
    }

    override fun destroy() {
        editor.destroy()
    }
}