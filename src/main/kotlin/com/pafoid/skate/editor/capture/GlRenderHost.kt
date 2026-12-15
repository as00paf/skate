package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOutcome
import com.pafoid.skate.editor.operations.CaptureRequest
import com.pafoid.skate.editor.operations.CaptureViewSpec
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.PlayWorld
import com.pafoid.skate.editor.operations.RenderHost
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.Assets.Strings.GAME_STRINGS
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import org.joml.Vector3f
import org.lwjgl.glfw.GLFW.glfwDestroyWindow
import java.io.File
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/**
 * The CLI's and MCP server's [RenderHost]: a hidden [Window] with its OpenGL device and a full [Engine] that opens the
 * session's project with the editor's own [ProjectManager], so assets load for real (the session's engine keeps them
 * as path references). Every GL call runs on one render thread owned by the host. The window is never shown: frames
 * render into the engine's offscreen target at the requested size and are read back ([com.pafoid.skate.engine.render.renderer.Renderer.readFrame]).
 *
 * The host never saves: its project is never closed through [ProjectManager.closeProject] (which writes dirty
 * scenes), only destroyed with its engine.
 */
class GlRenderHost(private val console: ((String, LogLevel) -> Unit)? = null) : RenderHost {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "skate-render-host").apply { isDaemon = true } }

    /** Render thread only. */
    private var gl: Gl? = null

    private class Gl(val window: Window, val engine: Engine, val projectFile: File) {
        /** Script errors of the capture running now; null between captures. */
        var scriptErrors: MutableList<String>? = null
    }

    override fun capture(request: CaptureRequest): CaptureOutcome = onRenderThread {
        val host = open(request.projectFile)
        try {
            capture(host, request)
        } catch (e: Exception) {
            // A failed capture can leave the engine mid-play: start over next time.
            destroy(host)
            throw e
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
        thread.submit(Callable(body)).get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }

    private fun open(projectFile: File): Gl {
        gl?.let { current ->
            if (current.projectFile == projectFile) return current
            destroy(current)
        }
        // The window is the composition root that creates the GL device; it stays hidden (only Window.show shows it).
        val window = try {
            Window(initialWidth = WINDOW_SIZE, initialHeight = WINDOW_SIZE, title = "skate capture", vsync = false)
        } catch (e: Exception) {
            throw OpFailure("${RenderHost.NO_DISPLAY}: ${e.message ?: e.javaClass.simpleName}")
        }
        var engine: Engine? = null
        try {
            engine = Engine()
            console?.let { engine.logger.consoleSink = it }
            engine.start(window.glfwWindow, window.device)
            // The game UI's text, as the editor's viewport loads it
            engine.gameStrings.addStrings(GAME_STRINGS)
            val projects = ProjectManager(engine)
            if (!projects.openProjectFile(projectFile)) throw OpFailure(projects.lastError ?: "Could not open ${projectFile.path} to render it")
            val host = Gl(window, engine, projectFile)
            engine.eventSystem.subscribe<ScriptErrorEvent> { event -> host.scriptErrors?.add(event.error.toString()) }
            return host.also { gl = it }
        } catch (e: Exception) {
            runCatching { engine?.destroy() }
            release(window)
            throw e
        }
    }

    /** The engine first, then the device, then its window. */
    private fun release(window: Window) {
        runCatching { window.device.close() }
        glfwDestroyWindow(window.glfwWindow)
    }

    private fun destroy(host: Gl) {
        if (gl === host) gl = null
        runCatching { host.engine.destroy() }
        release(host.window)
    }

    private fun capture(host: Gl, request: CaptureRequest): CaptureOutcome {
        val engine = host.engine
        val logs = engine.logger.logs
        val before = logs.lastOrNull()
        val scriptErrors = ArrayList<String>().also { host.scriptErrors = it }
        try {
            val copy = load(engine, request)
            engine.resizeFrameBuffer(request.width, request.height)
            val world = EngineWorld(engine, copy)
            val target = (request.view as? CaptureViewSpec.LookAt)?.let { find(copy, it.target) }
            val camera = (request.view as? CaptureViewSpec.Camera)?.let { find(copy, it.path) }
            fun aim() {
                engine.renderer.capture = CaptureView(cameraFor(request.view, camera, target), request.ui)
            }
            // World matrices and GPU resources settle in one edit-mode frame before anything is aimed or shot.
            world.renderLoadedState()
            world.waitForScripts()
            request.outDir.mkdirs()
            val shots = ArrayList<CaptureOutcome.Shot>()
            val frames = ArrayList<Pair<Int, CapturedFrame>>()
            val shotSet = request.shots.toSet()
            aim()
            val run = ScenePlayer(request.dt, request.timeline).play(world, request.lastFrame) { frame ->
                if (frame == 0) world.renderLoadedState()
                if (frame in shotSet) {
                    val image = engine.renderer.readFrame()
                    val file = File(request.outDir, "frame-%04d.png".format(frame))
                    CaptureImages.writePng(image, file)
                    shots += CaptureOutcome.Shot(frame, file)
                    if (request.sheet) frames += frame to image
                }
                aim()
            }
            val sheet = if (request.sheet) {
                File(request.outDir, "sheet.png").also { CaptureImages.writeSheet(frames.map { (f, image) -> CaptureImages.Cell(image, label(f, request.dt)) }, it) }
            } else {
                null
            }
            val logged = since(logs.toList(), before)
            val errors = (scriptErrors + logged.filter { it.level == LogLevel.ERROR }.map { it.message }).distinct()
            val warnings = logged.filter { it.level == LogLevel.WARN }.map { it.message }.distinct()
            return CaptureOutcome(shots, sheet, run, errors, warnings)
        } finally {
            host.scriptErrors = null
            engine.renderer.capture = null
        }
    }

    /** The session's scene state, swapped in for the host's copy of the scene (or opened, for a scene new since). */
    private fun load(engine: Engine, request: CaptureRequest): Scene {
        val manager = engine.sceneManager
        val copy = request.snapshot.decode(engine.serializer)
        copy.isDirty = false
        val existing = manager.openScenes.firstOrNull { it.name == request.sceneName }
        if (existing == null) {
            manager.openScene(copy)
        } else {
            if (manager.currentScene !== existing) manager.switchScene(existing)
            manager.replaceScene(existing, copy)
        }
        return copy
    }

    private fun find(scene: Scene, path: String): GameObject = path.split('/').fold(scene as GameObject) { node, name ->
        node.children.firstOrNull { it.name == name } ?: throw OpFailure("Entity '$path' not found in scene '${scene.name}'")
    }

    private fun cameraFor(view: CaptureViewSpec, camera: GameObject?, target: GameObject?): CaptureCamera = when (view) {
        CaptureViewSpec.Game -> CaptureCamera.Game
        is CaptureViewSpec.Camera -> try {
            CaptureCamera.Entity(camera!!)
        } catch (e: IllegalArgumentException) {
            throw OpFailure("'${view.path}' has no camera component")
        }
        is CaptureViewSpec.Free -> CaptureCamera.Free(Vector3f(view.position), view.yaw, view.pitch, view.fov)
        is CaptureViewSpec.LookAt -> {
            val at = target!!.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
                ?: throw OpFailure("'${view.target}' has no transform to look at")
            try {
                CaptureCamera.Free.lookingAt(Vector3f(view.position), at, view.fov)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("The free camera is at '${view.target}': move 'view' away from it")
            }
        }
    }

    /** The host engine playing the copy as the game does: systems, scripts, physics and rendering in [Engine.update]. */
    private class EngineWorld(private val engine: Engine, private val copy: Scene) : PlayWorld {
        override val input: InputSystem? = engine.systemManager.getSystem<InputSystem>()

        /** Draws the copy without simulating it (edit mode, dt 0): frame 0, the loaded state. */
        fun renderLoadedState() {
            engine.runtimePlaying = false
            engine.update(0f)
        }

        /** Source scripts compile on the engine's compiler thread: frame 1 must already run them, as `scene.run` does. */
        fun waitForScripts() {
            val scripting = engine.systemManager.getSystem<ScriptingSystem>() ?: return
            val deadline = System.nanoTime() + SCRIPT_COMPILE_TIMEOUT_NANOS
            while (scripting.isCompiling && System.nanoTime() < deadline) Thread.sleep(20)
        }

        override fun start() {
            engine.random.restart()
            // As the exported game: the engine runs the current scene once runtimePlaying is set (no Scene.start).
            engine.runtimePlaying = true
        }

        override fun step(dt: Float) = engine.update(dt)

        override fun stop() {
            engine.runtimePlaying = false
            copy.isRunning = false
            input?.stopTimeline()
        }
    }

    companion object {
        private const val WINDOW_SIZE = 64
        private const val SCRIPT_COMPILE_TIMEOUT_NANOS = 120_000_000_000L

        /** `frame 60  1.00 s`. */
        fun label(frame: Int, dt: Float): String = "frame $frame  %.2f s".format(Locale.ROOT, frame * dt)

        /** The entries logged after [before] (all of them when [before] is gone from the capped log, or null). */
        fun since(entries: List<LogEntry>, before: LogEntry?): List<LogEntry> {
            if (before == null) return entries
            val index = entries.indexOfFirst { it === before }
            return if (index < 0) entries else entries.subList(index + 1, entries.size)
        }
    }
}
