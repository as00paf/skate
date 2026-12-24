package com.pafoid.skate.editor

import com.pafoid.skate.editor.commands.scene.SwitchSceneCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.InputTimelines
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.findProjectFile
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.input.InputTimeline
import java.io.File

class EditorLaunchStartup(
    private val events: EventSystem,
    private val settings: EditorSettingsManager,
    private val sceneManager: SceneManager,
    private val undoRedo: UndoRedoManager,
    private val logger: LoggerService,
    private val playInput: (InputTimeline, onStarted: (unknownActions: List<String>) -> Unit) -> Unit = { _, _ -> },
) {
    fun start(launch: EditorLaunch, onFinished: (opened: Boolean) -> Unit = {}): Boolean {
        if (launch.ignored.isNotEmpty()) log("ignored arguments: ${launch.ignored.joinToString(" ")}", LogLevel.WARN)
        val path = launch.project ?: run {
            if (launch.scene != null || launch.play || launch.input != null) {
                log("--scene, --play and --input need --project; starting as usual", LogLevel.WARN)
            }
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
            if (event.opened) afterOpen(launch, file.absoluteFile.parentFile)
        }
        EditorViews.project.openAtStartup(file)
        return true
    }

    private fun afterOpen(launch: EditorLaunch, projectDir: File?) {
        launch.scene?.let { name ->
            val scene = sceneManager.openScenes.firstOrNull { it.name == name }
            if (scene == null) {
                log("scene '$name' not found (open: ${sceneManager.openScenes.joinToString { it.name }})", LogLevel.WARN)
            } else {
                if (sceneManager.currentScene !== scene) undoRedo.executeCommand(SwitchSceneCommand(scene, sceneManager))
                log("scene active: ${scene.name}")
            }
        }
        launch.input?.let { startInput(it, projectDir) }
        if (launch.play) {
            EditorViews.play.request(PlayRequest.Play)
            log("play requested in scene ${sceneManager.currentScene?.name}")
        }
    }

    private fun startInput(path: String, projectDir: File?) {
        val timeline = try {
            InputTimelines.load(path, projectDir)
        } catch (e: OpFailure) {
            log("input timeline not played: ${e.message}", LogLevel.ERROR)
            return
        }
        log("input timeline: ${timeline.events.size} events from $path, played when Play starts")
        playInput(timeline) { unknown ->
            log("input timeline playing (${timeline.events.size} events)")
            if (unknown.isNotEmpty()) {
                val names = unknown.joinToString()
                log("the input timeline names actions this game does not define: $names", LogLevel.WARN)
            }
        }
    }

    private fun log(message: String, level: LogLevel = LogLevel.INFO) =
        logger.log("${EditorLaunch.LOG_TAG} $message", level, source = "editor", outputToConsole = true)
}
