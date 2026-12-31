package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.objects.KeepPlayChangesCommand
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.systems.PlayEditHistory
import com.pafoid.skate.editor.systems.PlayInputRecorder
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.PlayModeController
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.playchanges.PlayChange
import com.pafoid.skate.editor.systems.playchanges.PlayChangeTracker
import com.pafoid.skate.editor.systems.playchanges.PlayChangesReview
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.PlayControls
import com.pafoid.skate.editor.ui.actions.PlayRequest
import com.pafoid.skate.editor.ui.windows.play.PlayChangesDialog
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.platform.PlatformRuntime
import java.io.File
import java.io.IOException

@Suppress("TooManyFunctions")
class PlayModeHandler(
    private val engine: Engine,
    private val undoRedoManager: UndoRedoManager,
    private val projectDir: () -> File? = { null },
    private val onInputRecorded: (File) -> Unit = {},
) : PlayControls {
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager
    private val pending = ArrayDeque<PlayRequest>()

    private val platform = PlatformRuntime(
        addSystem = { engine.systemManager.addSystem(it) },
        removeSystem = { engine.systemManager.removeSystem(it) },
        onFallback = { engine.logger.logGame("Play runs without Steam: $it", LoggerService.LogLevel.INFO) },
        onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
        net = engine::newNetSession,
    )

    val controller = PlayModeController(EngineHost(), platform)

    val inputRecorder = PlayInputRecorder({ engine.systemManager }, { engine.runtimePlaying })

    val playChanges = PlayChangeTracker()

    val playChangesReview = PlayChangesReview()

    fun keepPlayChanges(changes: List<PlayChange>) {
        if (changes.isNotEmpty()) undoRedoManager.executeCommand(KeepPlayChangesCommand(changes))
    }

    private var pendingTimeline: Pair<InputTimeline, (unknownActions: List<String>) -> Unit>? = null

    private var timelinePlaying = false

    private val editHistory = PlayEditHistory(undoRedoManager) { dropped ->
        engine.logger.logEditor("Stop dropped $dropped undo steps whose objects were not found again", LogLevel.WARN)
    }

    fun playInputAtNextPlay(timeline: InputTimeline, onStarted: (unknownActions: List<String>) -> Unit = {}) {
        pendingTimeline = timeline to onStarted
    }

    fun init() {
        undoRedoManager.addAppliedListener { if (controller.mode != PlayMode.EDIT) playChanges.record(it) }
        eventSystem.subscribe<ProjectEvent.Closing> {
            pending.clear()
            pendingTimeline = null
            finishInputTake()
            playChanges.clear()
            playChangesReview.clear()
            controller.stop()
            editHistory.drop()
        }
    }

    override val mode: PlayMode get() = controller.mode

    override val canReset: Boolean get() = controller.canReset

    override fun request(request: PlayRequest) {
        pending.addLast(request)
    }

    fun playFrames(frames: Int, dt: Float): Boolean {
        if (controller.mode != PlayMode.EDIT) return false
        controller.play()
        val started = controller.mode != PlayMode.EDIT
        if (started) {
            try {
                repeat(frames) { stepLoaded(dt) }
            } finally {
                finishInputTake()
                stop()
            }
        }
        return started
    }

    private fun stepLoaded(dt: Float) {
        engine.stepSimulation(dt)
        while (engine.isHeldForLoading) {
            Thread.sleep(LOADING_POLL_MILLIS)
            engine.stepSimulation(dt)
        }
    }

    fun update() {
        while (pending.isNotEmpty()) run(pending.removeFirst())
        val inPlay = controller.mode != PlayMode.EDIT
        if (inPlay != wasInPlay) {
            wasInPlay = inPlay
            val key = if (inPlay) "msg.console.play_started" else "msg.console.play_stopped"
            engine.logger.log(engine.stringManager.getString(key), LogLevel.ACTION)
        }
        if (inputRecorder.isRecording && controller.mode == PlayMode.EDIT) finishInputTake()
        updateLaunchTimeline()
    }

    private var wasInPlay = false

    private fun updateLaunchTimeline() {
        val input = { engine.systemManager.getSystem<InputSystem>() }
        if (timelinePlaying && controller.mode == PlayMode.EDIT) {
            timelinePlaying = false
            input()?.stopTimeline()
        }
        val (timeline, onStarted) = pendingTimeline?.takeIf { controller.mode != PlayMode.EDIT } ?: return
        pendingTimeline = null
        val system = input()
        if (system == null) {
            engine.logger.logEditor("Cannot play the input timeline: the engine has no input system", LogLevel.WARN)
        } else {
            timelinePlaying = true
            onStarted(system.playTimeline(timeline))
        }
    }

    private fun run(action: PlayRequest) {
        when (action) {
            PlayRequest.Play -> controller.play()
            PlayRequest.Pause -> controller.pause()
            PlayRequest.TogglePause -> controller.togglePause()
            PlayRequest.Stop -> {
                finishInputTake()
                stop()
            }
            PlayRequest.TogglePlay -> {
                if (controller.mode != PlayMode.EDIT) {
                    finishInputTake()
                    stop()
                } else {
                    controller.play()
                }
            }
            PlayRequest.Reset -> if (controller.canReset) {
                finishInputTake()
                controller.reset()
                playChanges.begin()
            }
            PlayRequest.ToggleInputRecording -> toggleInputTake()
            is PlayRequest.StopThen -> {
                finishInputTake()
                stop()
                action.then()
            }
        }
    }

    private fun stop() {
        val captured = if (controller.mode == PlayMode.EDIT) emptyList() else playChanges.capture()
        playChanges.clear()
        controller.stop()
        editHistory.putBack()
        val changes = playChanges.resolve(captured, sceneManager.openScenes)
        if (changes.isEmpty()) return
        playChangesReview.show(changes)
        EditorViews.windows.show(PLAY_CHANGES_WINDOW)
    }

    private fun toggleInputTake() {
        val scene = sceneManager.currentScene
        when {
            inputRecorder.isRecording -> finishInputTake()
            scene != null -> startInputTake(scene.name)
        }
    }

    private fun startInputTake(scene: String) {
        if (controller.mode == PlayMode.EDIT) controller.play()
        if (controller.mode == PlayMode.EDIT) return
        if (inputRecorder.start(scene)) {
            engine.logger.logEditor("Recording input actions in Play")
        } else {
            engine.logger.logEditor("Cannot record input: the engine has no input system", LogLevel.WARN)
        }
    }

    private fun finishInputTake() {
        if (!inputRecorder.isRecording) return
        val saved = try {
            Result.success(inputRecorder.stop(projectDir()))
        } catch (e: IOException) {
            Result.failure(e)
        }
        saved.onFailure { engine.logger.logError("Could not save the input recording", it, source = "editor") }
        saved.onSuccess { file ->
            if (file == null) {
                engine.logger.logEditor("Input recording ended with nothing to save", LogLevel.WARN)
            } else {
                engine.logger.logEditor("Input recorded to ${file.path}")
                onInputRecorded(file)
            }
        }
    }

    fun shutdown() {
        pending.clear()
        finishInputTake()
        playChanges.clear()
        playChangesReview.clear()
        controller.stop(restore = false)
        editHistory.drop()
        platform.shutdown()
    }

    private inner class EngineHost : PlayModeController.Host {
        override val isPlaying get() = engine.runtimePlaying
        override val isPaused get() = engine.paused && !engine.isHeldForLoading

        override fun setRuntimePlaying(playing: Boolean) {
            eventSystem.publish(EngineAction.SetRuntimePlaying(playing))
            if (!playing) {
                sceneManager.restoreForPlay = null
                sceneManager.openScenes.forEach { it.isRunning = false }
            }
        }

        override fun setRuntimePaused(paused: Boolean) = engine.setPaused(paused)

        override fun capture(): PlayModeController.Snapshot? {
            val active = sceneManager.currentScene ?: return null
            if (active.prefabSource != null) {
                engine.logger.logEditor("Play is not available while editing a prefab", LogLevel.WARN)
                return null
            }
            val saved = sceneManager.openScenes.map { SavedScene(it, ScenePlaySnapshot.capture(it, engine.serializer)) }
            playChangesReview.clear()
            playChanges.begin()
            editHistory.setAside(saved.map { it.live }) {
                saved.map { entry -> entry.live.takeIf { it in sceneManager.openScenes } }
            }
            saved.first { it.live === active }.entered = true
            sceneManager.restoreForPlay = { scene -> saved.firstOrNull { it.live === scene }?.let(::enter) }
            return PlayModeController.Snapshot { restore(saved, active) }
        }

        private fun enter(entry: SavedScene): Scene? {
            if (!entry.entered) {
                entry.entered = true
                return null
            }
            entry.live = entry.snapshot.restore(sceneManager, engine.serializer, entry.live)
            editHistory.scenesRestored()
            return entry.live
        }

        private fun restore(saved: List<SavedScene>, activeAtPlay: Scene) {
            val activeEntry = saved.firstOrNull { it.live === activeAtPlay }
            val current = sceneManager.currentScene
            saved.sortedByDescending { it.live === current }.forEach { entry ->
                if (entry.live in sceneManager.openScenes) {
                    entry.live = entry.snapshot.restore(sceneManager, engine.serializer, entry.live)
                }
            }
            activeEntry?.live?.takeIf { it in sceneManager.openScenes && it !== sceneManager.currentScene }
                ?.let { sceneManager.switchScene(it) }
            editHistory.scenesRestored()
        }
    }

    private class SavedScene(var live: Scene, val snapshot: ScenePlaySnapshot) {
        var entered = false
    }

    companion object {
        const val PLAY_CHANGES_WINDOW = PlayChangesDialog.NAME
        private const val LOADING_POLL_MILLIS = 5L
    }
}
