package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.render.video.VideoPreset

/** Why [ReplayRequestSystem] does not export a clip. */
enum class ReplayRefusal {
    /** The scene records no replay, or has recorded nothing yet. */
    NO_REPLAY,

    /** This platform, or this run, makes no videos. */
    UNSUPPORTED,

    /** Another export runs, or the Replay screen is open. */
    BUSY,

    /** Less than [ReplayTransport.MIN_CLIP_SECONDS] of the recording lies between the start and the end. */
    EMPTY_CLIP,
}

/**
 * From [start] to [end] seconds of the recording, limited to what is recorded; [hud] draws the game's UI into the
 * video. [onProgress] runs each frame of the export. [onDone] runs once: with [ReplayVideoState.Saved],
 * [ReplayVideoState.Failed], or [ReplayVideoState.Idle] when the export was cancelled.
 */
class ReplayClipRequest(
    val start: Double,
    val end: Double,
    val preset: VideoPreset,
    val hud: Boolean,
    val onProgress: (ReplayVideoState.Running) -> Unit = {},
    val onDone: (ReplayVideoState) -> Unit = {},
)

/**
 * What the game's own code asks of the scene's replay: to open the Replay screen, or to export a clip without it. A
 * request starts at the end of the frame, once that frame is recorded. During an export the scene is in replay mode,
 * filmed by its replay camera, and the game then resumes where it was.
 *
 * Main thread only.
 */
class ReplayRequestSystem(
    private val screen: ReplayScreenSystem,
    private val video: ReplayVideoExport,
    private val sources: ReplayScreenSources,
) : System() {
    override val runsInEditMode: Boolean get() = true
    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter get() = listOf(SceneReplaySystem::class)
    override val runsWhilePaused get() = true

    private class Export(val clip: ReplayClipRequest, val playback: ReplayPlayback, val enteredReplay: Boolean)

    private var opening = false
    private var waiting: ReplayClipRequest? = null
    private var running: Export? = null

    /** Seconds recorded that a replay can show; 0 when the scene records none. */
    val seconds: Double
        get() = sources.recording()?.recorder?.buffer?.let { it.endTime - it.startTime } ?: 0.0

    /** Whether there is something to replay. */
    val isAvailable: Boolean get() = scene.isRunning && seconds > 0.0

    /** Whether this platform makes videos. */
    val canExport: Boolean get() = video.isAvailable

    val isOpen: Boolean get() = opening || screen.isOpen

    /** True from an accepted [export] until its `onDone`. */
    val isExporting: Boolean get() = waiting != null || running != null

    /** Opens the Replay screen. False when there is nothing to replay, or while a video is exported. */
    fun open(): Boolean {
        if (!isAvailable || isExporting) return false
        opening = !screen.isOpen
        return true
    }

    /** Exports [request]; null when accepted, else why not, and then its callbacks never run. */
    fun export(request: ReplayClipRequest): ReplayRefusal? {
        val refusal = when {
            !isAvailable -> ReplayRefusal.NO_REPLAY
            !canExport -> ReplayRefusal.UNSUPPORTED
            isOpen || isExporting || video.isRunning -> ReplayRefusal.BUSY
            clip(request, seconds) == null -> ReplayRefusal.EMPTY_CLIP
            else -> null
        }
        if (refusal == null) waiting = request
        return refusal
    }

    /** Cancels the export of [export]; false when there is none. One that is already being saved is saved. */
    fun cancel(): Boolean {
        val cancelled = isExporting
        waiting?.let {
            waiting = null
            it.onDone(ReplayVideoState.Idle)
        }
        if (running != null) video.cancel()
        return cancelled
    }

    private fun clip(request: ReplayClipRequest, recorded: Double): ClosedFloatingPointRange<Double>? {
        val start = request.start.coerceIn(0.0, recorded)
        val end = request.end.coerceIn(0.0, recorded)
        return (start..end).takeIf { end - start >= ReplayTransport.MIN_CLIP_SECONDS - ROUNDING }
    }

    private fun begin(request: ReplayClipRequest) {
        val shown = scene.replay
        val playback = shown ?: sources.recording()?.playback()
        val clip = playback?.let { clip(request, it.endTime - it.startTime) }
        val taken = screen.isOpen || video.isRunning
        if (playback == null || clip == null || taken) return request.onDone(ReplayVideoState.Idle)
        scene.replay = playback
        sources.cameras()?.acceptsInput = false
        running = Export(request, playback, enteredReplay = shown == null)
        video.start(ReplayClip(playback, clip.start, clip.endInclusive, scene.name, request.hud), request.preset)
        sources.cameras()?.cut()
    }

    override fun update(dt: Float) {
        if (video.isRendering) return
        if (!scene.isRunning) return stop()
        if (opening) {
            opening = false
            screen.open()
        }
        waiting?.let {
            waiting = null
            begin(it)
        }
        follow()
    }

    private fun follow() {
        val export = running ?: return
        val state = video.state
        if (state is ReplayVideoState.Running) return export.clip.onProgress(state)
        running = null
        if (export.enteredReplay && scene.replay === export.playback) scene.replay = null
        sources.cameras()?.acceptsInput = true
        export.clip.onDone(state)
    }

    private fun stop() {
        opening = false
        if (cancel()) follow()
    }

    override fun init(scene: Scene) {
        stop()
        super.init(scene)
    }

    override fun destroy() {
        stop()
        super.destroy()
    }

    private companion object {
        const val ROUNDING = 1e-3
    }
}
