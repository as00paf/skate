package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.InputTimelineException
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.io.File

/** A scene copy a [ScenePlayer] steps: [HeadlessPlayWorld] for `scene.run`, the render host's engine for captures. */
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
 * Plays a copy of a scene with no window, as Play in the editor does on its snapshot: decoded from the scene's current
 * state, its source scripts run by [SceneScripts], the session's input system stepped before each frame so an input
 * timeline reaches it. The session's scene is not changed.
 */
class HeadlessPlayWorld(session: EditorSession, source: Scene) : PlayWorld {
    private val serializer = session.engine.serializer
    val copy: Scene = ScenePlaySnapshot.capture(source, serializer).decode(serializer).also(session.engine.sceneManager::resolveSceneReferences)
    override val input: InputSystem? = session.engine.systemManager.getSystem<InputSystem>()

    /** Scripts read the session's input system, the one the timeline plays on, as in Play. */
    val scripts = SceneScripts(
        copy,
        projectRoot = { serializer.assetPaths.projectRoot },
        readBytes = serializer.assetPaths::readBytes,
        services = input?.let { scriptInput(it) } ?: ScriptServices(),
    )

    override fun start() = copy.start()

    override fun step(dt: Float) {
        input?.update(dt)
        copy.update(dt)
        scripts.update(dt)
    }

    override fun stop() {
        input?.stopTimeline()
        try {
            scripts.close()
        } finally {
            copy.destroyScene()
        }
    }

    private fun scriptInput(input: InputSystem) = ScriptServices(
        input = ReaderScriptInput(input.reader),
        inputContexts = input.contexts,
        projectContext = { id -> input.projectActions.context(id) },
    )
}

/** The `input` option of the scene operations: a timeline file, or the timeline itself (JSONL or a JSON array). */
object InputTimelines {
    const val DOC = "Input timeline: a JSONL file (one {\"frame\", \"action\", \"value\"|\"press\"|\"tap\"} per line) or the events inline as a JSON array; actions are project input action ids"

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
