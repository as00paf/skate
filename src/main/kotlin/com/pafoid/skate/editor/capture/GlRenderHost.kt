package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureQuality
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.CaptureViewSpec
import com.pafoid.skate.editor.operations.EnginePlayWorld
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ReplayProgress
import com.pafoid.skate.editor.operations.ReplayVideoOutcome
import com.pafoid.skate.editor.operations.ReplayVideoRequest
import com.pafoid.skate.editor.operations.RunProject
import com.pafoid.skate.editor.operations.RunSaves
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.loadGameStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.capture.StreamingSettler
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UiInsets
import org.joml.Vector3f
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

class GlRenderHost(private val console: ((String, LogLevel) -> Unit)? = null) : RenderHost {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "skate-render-host").apply { isDaemon = true } }

    private var gl: Gl? = null

    private class Gl(val window: Window, val engine: Engine, val project: RunProject) {
        var scriptErrors: MutableList<String>? = null
    }

    override fun capture(request: CaptureRequest): CaptureOutcome = onRenderThread {
        val host = open(request.project, request.quality)
        try {
            capture(host, request)
        } catch (e: Exception) {
            destroy(host)
            throw e
        }
    }

    override fun exportReplay(request: ReplayVideoRequest, progress: ReplayProgress): ReplayVideoOutcome =
        onRenderThread {
            val host = open(request.project, request.quality)
            val engine = host.engine
            val log = RunLog(host, request.logTo)
            var done = false
            try {
                request.language?.let(engine.gameLocale.strings::setLocale)
                engine.uiDisplay.safeArea = UiInsets.NONE
                RunSaves.startEmpty(engine)
                val job = ReplayVideoJob(engine, host.project, request, progress)
                var streaming: StreamingWait? = null
                val video = job.run { scene ->
                    val wait = StreamingWait(engine, scene).also { streaming = it }
                    wait::settle
                }
                done = true
                video.copy(errors = log.errors(streaming?.timeout), warnings = video.warnings + log.warnings())
            } finally {
                request.module?.stopPlay(engine)
                log.close()
                engine.renderer.capture = null
                if (!done) destroy(host)
            }
        }

    override fun close() {
        try {
            onRenderThread { gl?.let(::destroy) }
        } finally {
            thread.shutdown()
        }
    }

    private fun <T> onRenderThread(body: () -> T): T = try {
        thread.submit(Callable { lendingDevice(gl?.window?.device, body) }).get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }

    private fun open(project: Project, quality: CaptureQuality): Gl {
        gl?.let { current ->
            if (current.project.canPlay(project, quality)) return current.also { it.project.use(project) }
            destroy(current)
        }
        val window = try {
            Window(initialWidth = WINDOW_SIZE, initialHeight = WINDOW_SIZE, title = "skate capture", vsync = false)
        } catch (e: Exception) {
            throw OpFailure("${RenderHost.NO_DISPLAY}: ${e.message ?: e.javaClass.simpleName}")
        }
        var engine: Engine? = null
        var opened: RunProject? = null
        try {
            quality.graphics(project).applyToEngine()
            engine = Engine(audioDevice = OfflineSound.device())
            console?.let { engine.logger.consoleSink = it }
            engine.start(window.glfwWindow, window.device)
            loadGameStrings(engine)
            opened = RunProject(engine, project, quality)
            val host = Gl(window, engine, opened)
            engine.eventSystem.subscribe<ScriptErrorEvent> { event -> host.scriptErrors?.add(event.error.toString()) }
            return host.also { gl = it }
        } catch (e: Exception) {
            runCatching { engine?.destroy() }
            opened?.close()
            release(window)
            throw e
        }
    }

    private fun release(window: Window) {
        runCatching { window.device.close() }
        glfwDestroyWindow(window.glfwWindow)
    }

    private fun destroy(host: Gl) {
        if (gl === host) gl = null
        runCatching { host.engine.destroy() }
        host.project.close()
        release(host.window)
    }

    private fun capture(host: Gl, request: CaptureRequest): CaptureOutcome {
        val engine = host.engine
        val log = RunLog(host, request.logTo)
        try {
            request.language?.let(engine.gameLocale.strings::setLocale)
            RunSaves.startEmpty(engine)
            val copy = EnginePlayWorld.load(engine, request.sceneName, request.snapshot)
            engine.resizeFrameBuffer(request.width, request.height)
            engine.uiDisplay.safeArea = request.safeArea
            val world = host.project.playWorld(copy, request.otherScenes)
            val target = (request.view as? CaptureViewSpec.LookAt)?.let { find(copy, it.target) }
            val camera = (request.view as? CaptureViewSpec.Camera)?.let { find(copy, it.path) }
            fun aim() {
                engine.renderer.capture = CaptureView(cameraFor(request.view, camera, target), request.ui)
            }
            val streaming = StreamingWait(engine, copy)
            world.settle()
            world.waitForScripts()
            request.outDir.mkdirs()
            request.framesDir.mkdirs()
            val shots = ArrayList<CaptureOutcome.Shot>()
            val frames = ArrayList<Pair<Int, CapturedFrame>>()
            val shotIndex = request.shots.withIndex().associate { (i, f) -> f to i }
            aim()
            val player = ScenePlayer(request.dt, request.timeline)
            val run = player.play(SoundingWorld(world, engine), request.lastFrame) { frame ->
                if (frame == 0) world.settle()
                val terrainChanged = streaming.settle(frame)
                shotIndex[frame]?.let { index ->
                    if (terrainChanged) streaming.render()
                    val image = engine.renderer.readFrame()
                    val file = request.shotFile(index, frame)
                    CaptureImages.writePng(image, file)
                    shots += CaptureOutcome.Shot(frame, file)
                    if (request.onSheet(frame)) frames += frame to image
                }
                if (frame == 0) request.module?.startPlay(engine)
                aim()
            }
            val sheet = if (request.sheet) {
                File(request.outDir, "sheet.png").also { CaptureImages.writeSheet(frames.map { (f, image) -> CaptureImages.Cell(image, label(f, request.dt)) }, it) }
            } else {
                null
            }
            return CaptureOutcome(shots, sheet, run, log.errors(streaming.timeout), log.warnings())
        } finally {
            request.module?.stopPlay(engine)
            log.close()
            engine.renderer.capture = null
        }
    }

    private class RunLog(private val host: Gl, private val logTo: LoggerService?) : AutoCloseable {
        private val logs = host.engine.logger.logs
        private val before = logs.lastOrNull()
        private val scriptErrors = ArrayList<String>().also { host.scriptErrors = it }

        private fun entries() = since(logs.toList(), before)

        private fun messages(level: LogLevel) =
            entries().filter { it.level == level }.map { it.message }

        fun errors(timeout: String?): List<String> =
            (scriptErrors + listOfNotNull(timeout) + messages(LogLevel.ERROR)).distinct()

        fun warnings(): List<String> = messages(LogLevel.WARN).distinct()

        override fun close() {
            host.scriptErrors = null
            logTo?.logs?.addAll(entries())
        }
    }

    private class StreamingWait(private val engine: Engine, private val scene: Scene) {
        private val settler = engine.systemManager.getSystem<TerrainStreamingSystem>()?.let { system ->
            StreamingSettler.forScene(scene, system, ::render)
        }

        var timeout: String? = null
            private set

        fun settle(frame: Int): Boolean {
            val settler = settler?.takeIf { timeout == null } ?: return false
            return when (val outcome = settler.settle()) {
                is StreamingSettler.Outcome.Settled -> outcome.changed
                is StreamingSettler.Outcome.TimedOut -> {
                    timeout = timeoutMessage(frame, settler.timeoutNanos, outcome.detail)
                    true
                }
            }
        }

        fun render() {
            engine.systemManager.render()
            engine.renderer.render(scene)
        }
    }

    private fun find(scene: Scene, path: String): GameObject = path.split('/').fold(scene as GameObject) { node, name ->
        node.children.firstOrNull { it.name == name } ?: throw OpFailure("Entity '$path' not found in scene '${scene.name}'")
    }

    private fun cameraFor(view: CaptureViewSpec, camera: GameObject?, target: GameObject?): CaptureCamera = when (view) {
        CaptureViewSpec.Game -> CaptureCamera.Game
        is CaptureViewSpec.Camera -> try {
            CaptureCamera.Entity(camera ?: throw OpFailure("Entity '${view.path}' not found"))
        } catch (e: IllegalArgumentException) {
            throw OpFailure("'${view.path}' has no camera component")
        }
        is CaptureViewSpec.Free -> CaptureCamera.Free(Vector3f(view.position), view.yaw, view.pitch, view.fov)
        is CaptureViewSpec.LookAt -> {
            val at = target?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
                ?: throw OpFailure("'${view.target}' has no transform to look at")
            try {
                CaptureCamera.Free.lookingAt(Vector3f(view.position), at, view.fov)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("The free camera is at '${view.target}': move 'view' away from it")
            }
        }
    }

    companion object {
        private const val WINDOW_SIZE = 64

        fun timeoutMessage(frame: Int, timeoutNanos: Long, detail: String): String =
            "Terrain streaming did not settle within ${timeoutNanos / 1_000_000_000} s after frame $frame ($detail): " +
                "this and later shots may differ from run to run"

        fun label(frame: Int, dt: Float): String = "frame $frame  %.2f s".format(Locale.ROOT, frame * dt)

        fun <T> lendingDevice(device: RhiDevice?, body: () -> T): T {
            val outside = RhiContext.device
            if (device != null) RhiContext.device = device
            try {
                return body()
            } finally {
                RhiContext.device = outside
            }
        }

        fun since(entries: List<LogEntry>, before: LogEntry?): List<LogEntry> {
            if (before == null) return entries
            val index = entries.indexOfFirst { it === before }
            return if (index < 0) entries else entries.subList(index + 1, entries.size)
        }
    }
}
