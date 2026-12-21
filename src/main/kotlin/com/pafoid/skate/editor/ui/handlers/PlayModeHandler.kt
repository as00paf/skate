package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.systems.PlayEditHistory
import com.pafoid.skate.editor.systems.PlayInputRecorder
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.PlayModeController
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.playchanges.PlayChangeTracker
import com.pafoid.skate.editor.systems.playchanges.PlayChangesReview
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

/**
 * Runs the Play actions once per frame. [projectDir] is where an input take is saved; [onInputRecorded]
 * tells the user where a take went.
 */
// One handler runs every Play action; splitting it would scatter the take and edit-history state they share.
@Suppress("TooManyFunctions")
class PlayModeHandler(
    private val engine: Engine,
    private val undoRedoManager: UndoRedoManager,
    private val projectDir: () -> File? = { null },
    private val onInputRecorded: (File) -> Unit = {},
) {
    private val eventSystem = engine.eventSystem
    private val sceneManager = engine.sceneManager
    private val pending = ArrayDeque<PlayModeAction>()

    private val platform = PlatformRuntime(
        addSystem = { engine.systemManager.addSystem(it) },
        removeSystem = { engine.systemManager.removeSystem(it) },
        onFallback = { engine.logger.logGame("Play runs without Steam: $it", LoggerService.LogLevel.INFO) },
        onWarning = { engine.logger.logGame(it, LoggerService.LogLevel.WARN) },
        net = engine::newNetSession,
    )

    val controller = PlayModeController(EngineHost(), platform)

    /** The Play input take (toolbar record button); it ends, and is saved, when Play stops or resets. */
    val inputRecorder = PlayInputRecorder({ engine.systemManager }, { engine.runtimePlaying })

    /** The fields edited while Play runs; on Stop, those that differ from the edit scene go to [playChangesReview]. */
    val playChanges = PlayChangeTracker()

    val playChangesReview = PlayChangesReview()

    /** The launch input timeline (`--input`) waiting for Play, with what to call when it starts. */
    private var pendingTimeline: Pair<InputTimeline, (unknownActions: List<String>) -> Unit>? = null

    /** True while the launch timeline plays: it stops, and lets go of its actions, when Play ends. */
    private var timelinePlaying = false

    /** The edit history set aside while Play runs; Stop puts it back. */
    private val editHistory = PlayEditHistory(undoRedoManager) { dropped ->
        engine.logger.logEditor("Stop dropped $dropped undo steps whose objects were not found again", LogLevel.WARN)
    }

    /**
     * Plays [timeline] once, from the first frame of the next Play (the one already running when Play has started):
     * [onStarted] gets the actions it names that the game does not define. It stops when that Play ends.
     */
    fun playInputAtNextPlay(timeline: InputTimeline, onStarted: (unknownActions: List<String>) -> Unit = {}) {
        pendingTimeline = timeline to onStarted
    }

    fun init() {
        undoRedoManager.addAppliedListener { if (controller.mode != PlayMode.EDIT) playChanges.record(it) }
        eventSystem.subscribe<PlayModeAction.Play> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.Pause> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.TogglePause> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.Stop> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.TogglePlay> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.Reset> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.StopThen> { pending.addLast(it) }
        eventSystem.subscribe<PlayModeAction.ToggleInputRecording> { pending.addLast(it) }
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

    /**
     * Plays the open scene through the editor's own Play for [frames] fixed steps of [dt] seconds and stops, as the
     * Play and Stop buttons do. False when Play cannot start (no scene, a prefab stage, Play already running).
     */
    fun playFrames(frames: Int, dt: Float): Boolean {
        if (controller.mode != PlayMode.EDIT) return false
        controller.play()
        val started = controller.mode != PlayMode.EDIT
        if (started) {
            try {
                repeat(frames) { engine.stepSimulation(dt) }
            } finally {
                finishInputTake()
                stop()
            }
        }
        return started
    }

    /** Runs the queued actions; called once per frame before the UI is drawn. */
    fun update() {
        while (pending.isNotEmpty()) run(pending.removeFirst())
        val inPlay = controller.mode != PlayMode.EDIT
        if (inPlay != wasInPlay) {
            wasInPlay = inPlay
            val key = if (inPlay) "msg.console.play_started" else "msg.console.play_stopped"
            engine.logger.log(engine.stringManager.getString(key), LogLevel.ACTION)
        }
        // Play ended some other way (a scene change, a script quitting): the take ends with it.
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

    private fun run(action: PlayModeAction) {
        when (action) {
            PlayModeAction.Play -> controller.play()
            PlayModeAction.Pause -> controller.pause()
            PlayModeAction.TogglePause -> controller.togglePause()
            PlayModeAction.Stop -> {
                finishInputTake()
                stop()
            }
            PlayModeAction.TogglePlay -> {
                if (controller.mode != PlayMode.EDIT) {
                    finishInputTake()
                    stop()
                } else {
                    controller.play()
                }
            }
            PlayModeAction.Reset -> if (controller.canReset) {
                // The take replays from the scene's start: a reset ends it where the scene went back.
                finishInputTake()
                controller.reset()
                // The reset scene has none of the edits made so far.
                playChanges.begin()
            }
            PlayModeAction.ToggleInputRecording -> toggleInputTake()
            is PlayModeAction.StopThen -> {
                finishInputTake()
                stop()
                action.then()
            }
        }
    }

    /** Stops Play; fields edited in Play that differ from the restored edit scene wait for Keep or Discard. */
    private fun stop() {
        val captured = if (controller.mode == PlayMode.EDIT) emptyList() else playChanges.capture()
        playChanges.clear()
        controller.stop()
        editHistory.putBack()
        val changes = playChanges.resolve(captured, sceneManager.openScenes)
        if (changes.isEmpty()) return
        playChangesReview.show(changes)
        eventSystem.publish(WindowAction.Show(PLAY_CHANGES_WINDOW))
    }

    /**
     * Ends and saves the running take, or starts one: from edit mode it starts Play too, so the take begins on the
     * scene's first frame, as `project.play` replays it.
     */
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

    /** Quitting: the scenes are discarded, so there is nothing to restore. */
    fun shutdown() {
        pending.clear()
        finishInputTake()
        playChanges.clear()
        playChangesReview.clear()
        controller.stop(restore = false)
        editHistory.drop()
        // Steam stays up between Plays; it is shut down once, here.
        platform.shutdown()
    }

    private inner class EngineHost : PlayModeController.Host {
        override val isPlaying get() = engine.runtimePlaying
        override val isPaused get() = engine.paused

        override fun setRuntimePlaying(playing: Boolean) {
            eventSystem.publish(EngineAction.SetRuntimePlaying(playing))
            // The engine only updates the current scene's flag; a scene left behind by a switch must stop too.
            if (!playing) sceneManager.openScenes.forEach { it.isRunning = false }
        }

        override fun setRuntimePaused(paused: Boolean) = engine.setPaused(paused)

        override fun capture(): PlayModeController.Snapshot? {
            val active = sceneManager.currentScene ?: return null
            // A prefab stage is not a level: Play does nothing until a scene is active.
            if (active.prefabSource != null) {
                engine.logger.logEditor("Play is not available while editing a prefab", LogLevel.WARN)
                return null
            }
            val saved = sceneManager.openScenes.map { SavedScene(it, ScenePlaySnapshot.capture(it, engine.serializer)) }
            // Play starts: the rows left from the last Stop go, and this Play's edits are recorded.
            playChangesReview.clear()
            playChanges.begin()
            editHistory.setAside(saved.map { it.live }) {
                saved.map { entry -> entry.live.takeIf { it in sceneManager.openScenes } }
            }
            return PlayModeController.Snapshot { restore(saved, active) }
        }

        /**
         * Every scene open at Play may have run (a tab switch, a script's scene switch): each one still open goes back
         * to its saved state, then the scene that was active at Play becomes active again.
         */
        private fun restore(saved: List<SavedScene>, activeAtPlay: Scene) {
            val activeEntry = saved.firstOrNull { it.live === activeAtPlay }
            // The scene that is current now first, so systems load once for it, then the others without a load.
            val current = sceneManager.currentScene
            saved.sortedByDescending { it.live === current }.forEach { entry ->
                if (entry.live in sceneManager.openScenes) {
                    entry.live = entry.snapshot.restore(sceneManager, engine.serializer, entry.live)
                }
            }
            activeEntry?.live?.takeIf { it in sceneManager.openScenes && it !== sceneManager.currentScene }
                ?.let { sceneManager.switchScene(it) }
            // Play's own steps reference the replaced objects; the edit history set aside follows the copies on Stop.
            editHistory.scenesRestored()
        }
    }

    /** One open scene's pre-Play state; [live] follows the scene through each restore. */
    private class SavedScene(var live: Scene, val snapshot: ScenePlaySnapshot)

    companion object {
        const val PLAY_CHANGES_WINDOW = PlayChangesDialog.NAME
    }
}
