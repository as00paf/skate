package com.pafoid.skate.editor

import com.pafoid.skate.editor.commands.scene.SwitchSceneCommand
import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.SceneManager
import java.io.File

/**
 * Opens the project of an [EditorLaunch] through the last-project load path (behind the loading screen), without
 * recording it as a recent or last project; then makes the launch scene active and enters Play. Every step is logged
 * with [EditorLaunch.LOG_TAG], to the editor console and stdout.
 */
class EditorLaunchStartup(
    private val events: EventSystem,
    private val settings: EditorSettingsManager,
    private val sceneManager: SceneManager,
    private val undoRedo: UndoRedoManager,
    private val logger: LoggerService,
) {
    /**
     * Starts opening the launch project; [onFinished] gets whether it opened, before the scene switch and Play.
     * Returns false when [launch] names no project or the project is not found: the editor then starts as usual.
     */
    fun start(launch: EditorLaunch, onFinished: (opened: Boolean) -> Unit = {}): Boolean {
        if (launch.ignored.isNotEmpty()) log("ignored arguments: ${launch.ignored.joinToString(" ")}", LogLevel.WARN)
        val path = launch.project ?: run {
            if (launch.scene != null || launch.play) log("--scene and --play need --project; starting as usual", LogLevel.WARN)
            return false
        }
        val file = try {
            findProjectFile(File(path))
        } catch (e: OpFailure) {
            log("project not opened: ${e.message}", LogLevel.ERROR)
            return false
        }
        log("opening project ${file.path}")
        settings.transientProjectFile = file
        var pending = true
        events.subscribe<ProjectEvent.LoadLastProjectFinished> { event ->
            if (!pending) return@subscribe
            pending = false
            if (!event.opened) log("project not opened: ${file.path}", LogLevel.ERROR) else log("project opened: ${file.path}")
            onFinished(event.opened)
            if (event.opened) afterOpen(launch)
        }
        events.publish(ProjectEvent.LaunchProjectRequested(file))
        return true
    }

    private fun afterOpen(launch: EditorLaunch) {
        launch.scene?.let { name ->
            val scene = sceneManager.openScenes.firstOrNull { it.name == name }
            if (scene == null) {
                log("scene '$name' not found (open: ${sceneManager.openScenes.joinToString { it.name }})", LogLevel.WARN)
            } else {
                if (sceneManager.currentScene !== scene) undoRedo.executeCommand(SwitchSceneCommand(scene, sceneManager))
                log("scene active: ${scene.name}")
            }
        }
        if (launch.play) {
            // Queued like the Play button: the controller runs it at the start of the next frame.
            events.publish(PlayModeAction.Play)
            log("play requested in scene ${sceneManager.currentScene?.name}")
        }
    }

    private fun log(message: String, level: LogLevel = LogLevel.INFO) =
        logger.log("${EditorLaunch.LOG_TAG} $message", level, source = "editor", outputToConsole = true)
}
