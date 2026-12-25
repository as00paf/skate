package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UiButtonClicked
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.replay.DirectDisk
import com.pafoid.skate.engine.ui.replay.FakePasses
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import com.pafoid.skate.engine.ui.replay.ReplayScreenSources
import com.pafoid.skate.engine.ui.replay.ReplayScreenSystem
import com.pafoid.skate.engine.ui.replay.ReplayVideoExport
import java.io.File
import java.util.concurrent.Executor
import kotlin.io.path.createTempDirectory

/** A game whose skater walks 1 m/s and whose Director runs [source] on [host]; its videos go to a temporary folder. */
class ReplayRig(host: ScriptHost, path: String, source: String, private val records: Boolean = true) : AutoCloseable {
    private class Walk(private val walked: Transform) : System() {
        override fun update(dt: Float) {
            walked.translation.x += dt
        }
    }

    private val dir = createTempDirectory("replay-script").toFile()
    private val events = EventSystem()
    private val logger = LoggerService()
    private val camera = GameObject("Camera").addComponent(Transform()).addComponent(CameraComponent())
    private val recording = SceneReplaySystem(activeCamera = { camera })
    private val cameras = ReplayCameraSystem()
    private val sources = ReplayScreenSources({ recording }, { cameras })
    val walked = Transform()
    val manager = SystemManager()
    val passes = FakePasses()
    val errors = ArrayList<String>()
    var freeBytes = Long.MAX_VALUE
    val video = ReplayVideoExport(passes, { scene.replay === it }, { _, _ -> }, DirectDisk()) { freeBytes }
    val pause = PauseMenuSystem(setFrozen = { manager.paused = it })
    val screen = ReplayScreenSystem(pause, video, sources)
    val requests = ReplayRequestSystem(screen, video, sources)
    val scene = level(path)

    /** What the script logged. */
    val logs: List<String> get() = logger.logs.filter { it.source == "game" }.map { it.message.substringAfter("] ") }

    val videos: List<String> get() = dir.walk().filter(File::isFile).map(File::getName).toList()

    init {
        pause.replay = screen
        video.store = DesktopVideoStore("Game", File(dir, "videos"), File(dir, "cache"), usableSpace = { freeBytes })
        events.subscribe<ScriptErrorEvent> { errors += it.error.toString() }
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(replay = { requests }),
            compileExecutor = Executor(Runnable::run),
            readBytes = { source.toByteArray() },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        listOf(
            Walk(walked), scripting, TransformSystem(), recording, ReplayPlayer(), cameras, pause, screen, requests,
            UiLayoutSystem({ UiScreenSize(1920, 1080) }),
        ).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
    }

    fun level(path: String) = Scene("Main").apply {
        isRunning = true
        if (records) addComponent(ReplayComponent(seconds = 20f, targetName = "Skater"))
        addChild(GameObject("Skater").addComponent(walked))
        addChild(camera)
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
        addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
    }

    fun run(frames: Int) = repeat(frames) { manager.update(video.beforeFrame(STEP)) }

    /** The player presses [button]. */
    fun click(button: GameObject) = events.publish(UiButtonClicked(button))

    override fun close() {
        video.close()
        manager.destroy()
        dir.deleteRecursively()
    }

    private companion object {
        const val STEP = 1f / 60f
    }
}
