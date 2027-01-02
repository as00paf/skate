package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.InputTimelineException
import com.pafoid.skate.engine.launcher.GameSceneRestart
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.OnlineIdentityStore
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import java.io.File

interface PlayWorld {
    val input: InputSystem?

    fun start()

    fun step(dt: Float)

    fun stop()
}

class ScenePlayer(val dt: Float, val timeline: InputTimeline? = null) {
    init {
        require(dt > 0f) { "dt must be positive, was $dt" }
    }

    data class Run(val frames: Int, val wallMillis: Double, val unknownActions: List<String>)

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

class EnginePlayWorld(val engine: Engine, loaded: Scene) : PlayWorld {
    override val input: InputSystem? = engine.systemManager.getSystem<InputSystem>()

    var copy: Scene = loaded
        private set

    private var restart: GameSceneRestart? = null
    private var visited: GameSceneRestart? = null
    private var previousRestart: (() -> Unit)? = null

    fun settle() {
        engine.runtimePlaying = false
        engine.update(0f)
    }

    fun waitForScripts() {
        val scripting = engine.systemManager.getSystem<ScriptingSystem>() ?: return
        val deadline = System.nanoTime() + SCRIPT_COMPILE_TIMEOUT_NANOS
        while (scripting.isCompiling && System.nanoTime() < deadline) Thread.sleep(20)
    }

    override fun start() {
        engine.random.restart()
        installRestart()
        engine.runtimePlaying = true
        copy.isRunning = true
        engine.systemManager.getSystem<PhysicsSystem>()?.prepareForPlay()
        startScripts()
    }

    private fun installRestart() {
        val sceneRestart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
        restart = sceneRestart
        engine.sceneManager.restoreForPlay = sceneRestart::restore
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
        restart?.let {
            it.stopFollowing()
            visited = it
        }
        restart = null
        engine.sceneManager.restoreForPlay = null
        previousRestart?.let { engine.pauseActions.restart = it }
        previousRestart = null
    }

    private fun startScripts() {
        val scripting = engine.systemManager.getSystem<ScriptingSystem>() ?: return
        val deadline = System.nanoTime() + SCRIPT_COMPILE_TIMEOUT_NANOS
        scripting.update(0f)
        while (scripting.isCompiling && System.nanoTime() < deadline) {
            Thread.sleep(SCRIPT_POLL_MILLIS)
            scripting.update(0f)
        }
    }

    fun restoreScenes() {
        visited?.restoreAll()
        visited?.close()
        visited = null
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
            val existing = snapshot.sourceFile?.let { file -> manager.openScenes.firstOrNull { it.sourceFile == file } }
                ?: manager.openScenes.firstOrNull { it.name == sceneName }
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

data class HeadlessOnline(val serviceUrl: String = System.getenv(ENV).orEmpty().trim()) {
    companion object {
        const val ENV = "SKATE_ONLINE_URL"
    }
}

class RunScenes(val name: String, val start: ScenePlaySnapshot, val others: List<ScenePlaySnapshot> = emptyList()) {
    companion object {
        fun of(session: EditorSession, start: Scene): RunScenes {
            val snapshot = ScenePlaySnapshot.capture(start, session.engine.serializer)
            return RunScenes(start.name, snapshot, session.scenesBeside(start))
        }
    }
}

class HeadlessPlayEngine(
    project: Project,
    private val logTo: LoggerService? = null,
    val online: HeadlessOnline? = null,
    private val ownsOnline: Boolean = true,
) : AutoCloseable {
    val engine = Engine(referenceOnlyAssets = true)

    private var scriptErrors: MutableList<ScriptError>? = null

    private val opened: RunProject = try {
        engine.logger.consoleSink = { _, _ -> }
        engine.startHeadless()
        RunProject(engine, project)
    } catch (e: Exception) {
        runCatching { engine.destroy() }
        throw e
    }

    val savesDir: File? get() = opened.savesDir

    private var onlineDir: File? = null
    private var onlineStarts = 0

    init {
        if (online != null) engine.systemManager.getSystem<ScriptingSystem>()?.waitForOnline = true
        engine.eventSystem.subscribe<ScriptErrorEvent> { event -> scriptErrors?.add(event.error) }
    }

    fun canPlay(project: Project): Boolean = opened.canPlay(project)

    fun use(project: Project) = opened.use(project)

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
            opened.project.online.copy(serviceUrl = service),
            directory = directory,
            platform = NoOpPlatformServices(),
            log = { engine.logger.log(it, LogLevel.WARN, source = "engine") },
        )
    }

    private fun stopOnline() {
        if (online != null && ownsOnline) Online.shutdown()
    }

    class Played(val run: ScenePlayer.Run, val copy: Scene, val scriptErrors: List<ScriptError>)

    fun play(
        sceneName: String,
        snapshot: ScenePlaySnapshot,
        module: ProjectModuleHost? = null,
        play: (PlayWorld) -> ScenePlayer.Run,
    ): Played = play(RunScenes(sceneName, snapshot), module, play)

    fun play(scenes: RunScenes, module: ProjectModuleHost? = null, play: (PlayWorld) -> ScenePlayer.Run): Played =
        prepare(scenes, module).use { prepared ->
            val run = play(prepared.world)
            Played(run, prepared.world.copy, prepared.scriptErrors)
        }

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

    fun prepare(
        scenes: RunScenes,
        module: ProjectModuleHost? = null,
        logPrefix: String = "",
        joinPlay: Boolean = false,
    ): Prepared {
        val errors = ArrayList<ScriptError>().also { scriptErrors = it }
        val logged = engine.logger.logs.lastOrNull()
        try {
            RunSaves.startEmpty(engine)
            restartOnline()
            val world = opened.playWorld(EnginePlayWorld.load(engine, scenes.name, scenes.start), scenes.others)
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
        entries.drop(start).forEach {
            val engineWarning = it.level == LogLevel.WARN && it.source == "engine"
            to.log(prefix + it.message, it.level, it.source, outputToConsole = engineWarning, throwable = it.throwable)
        }
    }

    override fun close() {
        try {
            runCatching { stopOnline() }
            engine.destroy()
        } finally {
            opened.close()
        }
    }
}

object InputTimelines {
    const val WHAT = "actions are project input action ids; a \"code\" instead of \"action\" presses a raw key or " +
        "button, named as in ctx.controls (key.t, mouse.left, pad.a, axis.left_x.neg); " +
        "text is typed into the focused UI text input"

    const val DOC = "Input timeline: a JSONL file (one {\"frame\", \"action\", \"value\"|\"press\"|\"tap\"} or " +
        "{\"frame\", \"text\"} per line) or the events inline as a JSON array; $WHAT"

    fun param(doc: String) = OpParam("input", OpParamType.STRING, required = false, doc = doc, orArray = true)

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
