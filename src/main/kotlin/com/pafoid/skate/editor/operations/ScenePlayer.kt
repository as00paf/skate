package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.InputTimelineException
import com.pafoid.skate.engine.launcher.GameSceneRestart
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.OnlineIdentityStore
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import java.io.File

/** A scene copy a [ScenePlayer] steps: [EnginePlayWorld] on a headless engine for `scene.run`, on the render host's engine for captures. */
interface PlayWorld {
    /** The input system an input timeline plays on; null when this world has none. */
    val input: InputSystem?

    /** Before frame 1: the copy starts running. */
    fun start()

    /** One simulated frame of [dt] seconds: input first (an input timeline steps there), then the scene. */
    fun step(dt: Float)

    /** After the last frame, also when a frame threw: lets go of the timeline and anything [start] began. */
    fun stop()
}

/**
 * The fixed-step loop `scene.run`, `scene.capture` (and `scene.record`) share: same copy, same step, same timeline,
 * so a capture shows the frame `scene.run` simulated. Frame 0 is the loaded state; frame n comes after n steps.
 */
class ScenePlayer(val dt: Float, val timeline: InputTimeline? = null) {
    init {
        require(dt > 0f) { "dt must be positive, was $dt" }
    }

    /** [wallMillis] counts the steps only, not what [play]'s `onFrame` did (a readback, a PNG). */
    data class Run(val frames: Int, val wallMillis: Double, val unknownActions: List<String>)

    /**
     * Steps [world] [frames] times, calling [onFrame] with 0 before the first step and with each frame number after
     * its step. The timeline starts on frame 1 (its frame 0 is the first step). Unknown actions in the timeline are
     * returned, not thrown: their events change nothing.
     */
    fun play(world: PlayWorld, frames: Int, onFrame: (Int) -> Unit = {}): Run {
        require(frames >= 0) { "frames must be 0 or more, was $frames" }
        var stepNanos = 0L
        try {
            onFrame(0)
            val unknown = timeline?.let { t ->
                val input = world.input ?: throw OpFailure("This scene copy has no input system to play the input timeline on")
                input.playTimeline(t)
            }.orEmpty()
            world.start()
            for (frame in 1..frames) {
                val start = System.nanoTime()
                world.step(dt)
                stepNanos += System.nanoTime() - start
                onFrame(frame)
            }
            return Run(frames, stepNanos / 1_000_000.0, unknown)
        } finally {
            world.stop()
        }
    }
}

/**
 * An engine playing a scene copy as the game does: [Engine.update] runs every system (physics, gameplay, animation,
 * AI, scripts) and the scene. `scene.run` plays on a [HeadlessPlayEngine], `scene.capture` on the render host's
 * engine, which also draws; both step the same way, so a capture shows the frame `scene.run` simulated.
 */
class EnginePlayWorld(val engine: Engine, loaded: Scene) : PlayWorld {
    override val input: InputSystem? = engine.systemManager.getSystem<InputSystem>()

    /**
     * The scene the run plays: the loaded copy, and from [stop] on the scene current when the run ended, which a
     * restart (`ctx.scene.restart()`) or a script's scene load may have replaced.
     */
    var copy: Scene = loaded
        private set

    private var restart: GameSceneRestart? = null
    private var previousRestart: (() -> Unit)? = null

    /** One edit-mode frame (dt 0) that simulates nothing: world matrices, bodies and resources settle. Frame 0. */
    fun settle() {
        engine.runtimePlaying = false
        engine.update(0f)
    }

    /** Source scripts compile on the engine's compiler thread (a headless engine at once); [start] creates them. */
    fun waitForScripts() {
        val scripting = engine.systemManager.getSystem<ScriptingSystem>() ?: return
        val deadline = System.nanoTime() + SCRIPT_COMPILE_TIMEOUT_NANOS
        while (scripting.isCompiling && System.nanoTime() < deadline) Thread.sleep(20)
    }

    /**
     * The copy runs from frame 1: as the exported game, the engine runs the current scene once runtimePlaying is set
     * (no Scene.start). [Engine.update] only marks the scene running after its systems ran, so it is marked here, and
     * the scripts are created (compiled, `onCreate`) before frame 1, whatever their compile thread took: frame 1 runs
     * them on every run, not frame 2 or 3 depending on when the compile came back.
     */
    override fun start() {
        engine.random.restart()
        installRestart()
        engine.runtimePlaying = true
        copy.isRunning = true
        startScripts()
    }

    /**
     * The engine's Restart (pause menu and `ctx.scene.restart()`, run once the frame is done) restores the current
     * scene as it was when it became current, then replays the run's random values, as the exported game does.
     */
    private fun installRestart() {
        val sceneRestart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
        restart = sceneRestart
        previousRestart = engine.pauseActions.restart
        engine.pauseActions.restart = {
            val name = engine.sceneManager.currentScene?.name
            if (sceneRestart.restart()) {
                engine.random.restart()
                engine.logger.log("Restarted scene $name", LogLevel.ACTION)
            }
        }
    }

    private fun removeRestart() {
        restart?.close()
        restart = null
        previousRestart?.let { engine.pauseActions.restart = it }
        previousRestart = null
    }

    /**
     * Updates the scripting system alone at dt 0 until no script is compiling: the first update creates the scripts
     * and asks for their compiles (cached by [waitForScripts]), a later one applies them. Nothing else simulates.
     */
    private fun startScripts() {
        val scripting = engine.systemManager.getSystem<ScriptingSystem>() ?: return
        val deadline = System.nanoTime() + SCRIPT_COMPILE_TIMEOUT_NANOS
        scripting.update(0f)
        while (scripting.isCompiling && System.nanoTime() < deadline) {
            Thread.sleep(SCRIPT_POLL_MILLIS)
            scripting.update(0f)
        }
    }

    override fun step(dt: Float) = engine.update(dt)

    override fun stop() {
        if (restart != null) engine.sceneManager.currentScene?.let { copy = it }
        removeRestart()
        engine.runtimePlaying = false
        copy.isRunning = false
        input?.stopTimeline()
    }

    companion object {
        private const val SCRIPT_COMPILE_TIMEOUT_NANOS = 120_000_000_000L
        private const val SCRIPT_POLL_MILLIS = 5L

        /**
         * [snapshot] (the session's scene as it is now, unsaved edits included) decoded into [engine] as its current
         * scene: swapped in for the engine's copy of [sceneName], or opened when the scene is new since.
         */
        fun load(
            engine: Engine,
            sceneName: String,
            snapshot: ScenePlaySnapshot,
            prepare: (Scene) -> Unit = {},
        ): Scene {
            val manager = engine.sceneManager
            val copy = snapshot.decode(engine.serializer)
            prepare(copy)
            copy.isDirty = false
            val existing = manager.openScenes.firstOrNull { it.name == sceneName }
            if (existing == null) {
                manager.openScene(copy)
            } else {
                if (manager.currentScene !== existing) manager.switchScene(existing)
                manager.replaceScene(existing, copy)
            }
            return copy
        }
    }
}

/**
 * The online client of headless runs (`ctx.leaderboards`): the project's Online settings, but never the live
 * service. [serviceUrl] is a test service ([ENV], a local fake); blank, the local board answers.
 */
data class HeadlessOnline(val serviceUrl: String = System.getenv(ENV).orEmpty().trim()) {
    companion object {
        /** A test service for `ctx.leaderboards` in headless runs (docs/scripting-api.md). */
        const val ENV = "SKATE_ONLINE_URL"
    }
}

/**
 * The engine `scene.run` plays on: [Engine.startHeadless] (every simulation system, no window, GL or audio) with the
 * session's project opened by the editor's own [ProjectManager]. One per session, opened on first use
 * ([EditorSession.playEngine]); it never saves: its project is never closed, only destroyed with its engine. What a
 * run logs is copied to [logTo] (the session's log, so `logs.list` shows it); the engine itself prints nothing.
 *
 * With [online], the scripts' `ctx.leaderboards` answer the frame after each call ([ScriptingSystem.waitForOnline]).
 * [Online] is one per process: when [ownsOnline], this engine starts it for each run and shuts it down on [close];
 * the clients of a net run share the host's.
 */
class HeadlessPlayEngine(
    val projectFile: File,
    private val logTo: LoggerService? = null,
    val online: HeadlessOnline? = null,
    private val ownsOnline: Boolean = true,
) : AutoCloseable {
    val engine = Engine(referenceOnlyAssets = true)

    private var scriptErrors: MutableList<ScriptError>? = null

    var savesDir: File? = null
        private set

    private var projectOnline = OnlineSettings()
    private var onlineDir: File? = null
    private var onlineStarts = 0

    init {
        try {
            engine.logger.consoleSink = { _, _ -> }
            engine.startHeadless()
            val projects = ProjectManager(engine)
            if (!projects.openProjectFile(projectFile)) throw OpFailure(projects.lastError ?: "Could not open ${projectFile.path} to run it")
            savesDir = RunSaves.redirect(engine, projects.currentProject?.name)
            projectOnline = projects.currentProject?.online ?: OnlineSettings()
            if (online != null) engine.systemManager.getSystem<ScriptingSystem>()?.waitForOnline = true
            engine.eventSystem.subscribe<ScriptErrorEvent> { event -> scriptErrors?.add(event.error) }
        } catch (e: Exception) {
            runCatching { stopOnline() }
            runCatching { engine.destroy() }
            RunSaves.delete(savesDir)
            throw e
        }
    }

    /** Late writes stay in the old folder; the install moves on, as a service accepts few new ones per hour. */
    fun restartOnline() {
        val service = online?.takeIf { ownsOnline }?.serviceUrl ?: return
        Online.shutdown()
        val previous = onlineDir
        val directory = savesDir?.let { File(it, "Online-${++onlineStarts}") }
        if (service.isNotEmpty() && previous != null && directory != null) {
            File(previous, OnlineIdentityStore.FILE_NAME).takeIf { it.isFile }
                ?.copyTo(File(directory, OnlineIdentityStore.FILE_NAME))
        }
        onlineDir = directory
        Online.start(
            projectOnline.copy(serviceUrl = service),
            directory = directory,
            platform = NoOpPlatformServices(),
            log = { engine.logger.log(it, LogLevel.WARN, source = "engine") },
        )
    }

    private fun stopOnline() {
        if (online != null && ownsOnline) Online.shutdown()
    }

    /** What [play] did: [copy] stays loaded (stopped) until the next run, so its end state can be read. */
    class Played(val run: ScenePlayer.Run, val copy: Scene, val scriptErrors: List<ScriptError>)

    /** Plays [snapshot] for [frames] frames with [player]; as the other [play]. */
    fun play(
        sceneName: String,
        snapshot: ScenePlaySnapshot,
        player: ScenePlayer,
        frames: Int,
        module: ProjectModuleHost? = null,
    ): Played = play(sceneName, snapshot, module) { player.play(it, frames) }

    /**
     * Plays [snapshot] with [play] (a [ScenePlayer.play] on the world it is given); script errors are collected, not
     * thrown. [module]'s `install` (systems, options, handlers) runs on this engine for the run, as Play does, and is
     * released after it.
     */
    fun play(
        sceneName: String,
        snapshot: ScenePlaySnapshot,
        module: ProjectModuleHost? = null,
        play: (PlayWorld) -> ScenePlayer.Run,
    ): Played =
        prepare(sceneName, snapshot, module).use { prepared ->
            val run = play(prepared.world)
            Played(run, prepared.world.copy, prepared.scriptErrors)
        }

    /**
     * A loaded copy ready to play: [world] is settled and its scripts compiled; [module] (when given) is installed on
     * this engine. [close] releases the module on this engine only (the other peers of a net run keep it), stops
     * collecting script errors and copies what the engine logged to `logTo`, each line prefixed with [logPrefix]
     * (`[Client 1] ` in a net run). Several engines can hold one each at once.
     */
    inner class Prepared internal constructor(
        val world: EnginePlayWorld,
        private val errors: MutableList<ScriptError>,
        private val module: ProjectModuleHost?,
        private val logged: LoggerService.LogEntry?,
        private val logPrefix: String,
    ) : AutoCloseable {
        val scriptErrors: List<ScriptError> get() = errors.toList()

        override fun close() {
            try {
                module?.stopPlay(engine)
            } finally {
                release(logged, logPrefix)
            }
        }
    }

    /**
     * Loads [snapshot] as [prepare]'s copy; [close][Prepared.close] it after the run. [module] starts a Play on this
     * engine, or with [joinPlay] joins the one a host already started (a client of `scene.run --clients`).
     */
    fun prepare(
        sceneName: String,
        snapshot: ScenePlaySnapshot,
        module: ProjectModuleHost? = null,
        logPrefix: String = "",
        joinPlay: Boolean = false,
    ): Prepared {
        val errors = ArrayList<ScriptError>().also { scriptErrors = it }
        val logged = engine.logger.logs.lastOrNull()
        try {
            RunSaves.startEmpty(engine)
            restartOnline()
            val world = EnginePlayWorld(engine, EnginePlayWorld.load(engine, sceneName, snapshot))
            world.settle()
            world.waitForScripts()
            if (joinPlay) module?.joinPlay(engine) else module?.startPlay(engine)
            return Prepared(world, errors, module, logged, logPrefix)
        } catch (e: Exception) {
            release(logged, logPrefix)
            throw e
        }
    }

    private fun release(logged: LoggerService.LogEntry?, logPrefix: String) {
        scriptErrors = null
        logTo?.let { copyLogsSince(logged, it, logPrefix) }
    }

    private fun copyLogsSince(before: LoggerService.LogEntry?, to: LoggerService, prefix: String) {
        val entries = engine.logger.logs.toList()
        val start = before?.let { b -> entries.indexOfFirst { it === b } + 1 } ?: 0
        entries.drop(start).forEach { to.log(prefix + it.message, it.level, it.source, throwable = it.throwable) }
    }

    override fun close() {
        try {
            runCatching { stopOnline() }
            engine.destroy()
        } finally {
            RunSaves.delete(savesDir)
        }
    }
}

/** The `input` option of the scene operations: a timeline file, or the timeline itself (JSONL or a JSON array). */
object InputTimelines {
    const val DOC = "Input timeline: a JSONL file (one {\"frame\", \"action\", \"value\"|\"press\"|\"tap\"} or " +
        "{\"frame\", \"text\"} per line) or the events inline as a JSON array; " +
        "actions are project input action ids, text is typed into the focused UI text input"

    /**
     * Inline when [value] starts with `[` or `{`; otherwise a file, relative to the working directory or, when not
     * found there, to [projectDir].
     */
    fun load(value: String, projectDir: File?): InputTimeline {
        val trimmed = value.trim()
        val text = if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            value
        } else {
            val file = File(trimmed).takeIf { it.isAbsolute || it.isFile } ?: projectDir?.let { File(it, trimmed) } ?: File(trimmed)
            if (!file.isFile) throw OpFailure("Input timeline not found: $trimmed")
            file.readText()
        }
        return try {
            InputTimeline.parse(text)
        } catch (e: InputTimelineException) {
            throw OpFailure("Input timeline: ${e.message}")
        }
    }
}
