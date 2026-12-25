package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.audio.replay.AudioTimeGrid
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.capture.StreamingSettler
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiReadback
import com.pafoid.skate.engine.render.video.EncodeQueue
import com.pafoid.skate.engine.render.video.Nv12Converter
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoFrameFormat

/**
 * An export under way ([ReplayExporter.start]). Call [step] between two engine updates until it returns false, then
 * read [result]. Between steps the engine draws the window at its own size again, so a progress screen can show; give
 * those updates a zero time step, or a smoothed replay camera moves between the video's frames.
 */
class ReplayExport internal constructor(
    private val engine: Engine,
    private val device: RhiDevice,
    private val scene: Scene,
    private val request: ReplayExportRequest,
    encoder: VideoEncoder,
) {
    private val video = request.video
    private val playback = request.playback
    private val grid = AudioTimeGrid(video.fps, video.fps)
    private val inTime = playback.inMark
    private val area = IntRect(0, 0, video.width, video.height)
    private val queue = EncodeQueue(encoder, video)
    private val nv12 = if (encoder.frameFormat == VideoFrameFormat.NV12) {
        Nv12Converter(device) { engine.assetsManager.getShader(EngineDefaults.Shaders.VIDEO_NV12) }
    } else {
        null
    }
    private val readbacks = ArrayDeque<RhiReadback>()
    private val warnings = ArrayList<String>()
    private var settler = engine.systemManager.getSystem<TerrainStreamingSystem>()?.let {
        StreamingSettler.forScene(scene, it, ::draw)
    }

    private val replayBefore = scene.replay
    private val timeBefore = playback.time
    private val playingBefore = playback.playing
    private var outcome: ReplayExportResult? = null

    val totalFrames: Int = request.frames

    /** Frames rendered so far. */
    var framesDone = 0
        private set

    val isDone: Boolean get() = outcome != null

    /** Available once [step] returned false or after [cancel]. */
    val result: ReplayExportResult get() = checkNotNull(outcome) { "the export is still running" }

    init {
        scene.replay = playback
    }

    /**
     * Renders frames for about [budgetMillis] (at least one). Returns whether the video is still unfinished. Without
     * [waitForEncoder] a call returns instead of waiting for the encoder, also while it completes the file, so it may
     * render nothing. A failure deletes the file, puts everything back and throws.
     */
    @Suppress("TooGenericExceptionCaught")
    fun step(budgetMillis: Long = DEFAULT_BUDGET_MILLIS, waitForEncoder: Boolean = true): Boolean {
        if (isDone) return false
        try {
            if (framesDone < totalFrames && (waitForEncoder || queue.isReady)) {
                renderFor(budgetMillis * NANOS_PER_MILLI, waitForEncoder)
            }
            if (framesDone == totalFrames) finish(waitForEncoder)
        } catch (e: Throwable) {
            runCatching { abandon() }.exceptionOrNull()?.let(e::addSuppressed)
            throw e
        }
        return !isDone
    }

    private fun finish(wait: Boolean) {
        while (readbacks.isNotEmpty() && (wait || queue.isReady)) encodeOldest()
        if (readbacks.isEmpty() && queue.finish(wait)) end(cancelled = false)
    }

    /** Stops the export and deletes the unfinished file; does nothing when it is done. */
    fun cancel() {
        if (!isDone) abandon()
    }

    private fun renderFor(budgetNanos: Long, wait: Boolean) {
        val renderer = engine.renderer
        val captureBefore = renderer.capture
        val width = renderer.frameBuffer.width
        val height = renderer.frameBuffer.height
        val began = System.nanoTime()
        engine.resizeFrameBuffer(video.width, video.height)
        renderer.capture = CaptureView(request.camera, request.ui)
        try {
            do {
                renderFrame(framesDone)
                framesDone++
                val more = framesDone < totalFrames && (wait || queue.isReady)
            } while (more && System.nanoTime() - began < budgetNanos)
        } finally {
            renderer.capture = captureBefore
            engine.resizeFrameBuffer(width, height)
        }
    }

    private fun renderFrame(frame: Int) {
        playback.playing = false
        playback.seek(grid.timeOf(frame.toLong(), inTime))
        engine.update(1f / video.fps)
        check(scene.replay === playback && engine.sceneManager.currentScene === scene) {
            "the scene left the replay during the export"
        }
        settleTerrain(frame)
        val drawn = engine.renderer.frameBuffer.target
        readbacks += nv12?.read(drawn.colorTexture()) ?: device.readPixelsAsync(drawn, 0, area, PixelFormat.RGBA8)
        if (readbacks.size == READBACKS) encodeOldest()
    }

    private fun settleTerrain(frame: Int) {
        when (val terrain = settler?.settle() ?: return) {
            is StreamingSettler.Outcome.Settled -> if (terrain.changed) draw()
            is StreamingSettler.Outcome.TimedOut -> {
                settler = null
                draw()
                warnings += "The terrain did not finish loading at frame $frame (${terrain.detail}): " +
                    "parts may be missing"
            }
        }
    }

    private fun draw() {
        engine.systemManager.render()
        engine.renderer.render(scene)
    }

    private fun encodeOldest() {
        readbacks.removeFirst().use { readback -> queue.write(readback::read) }
    }

    private fun abandon() {
        try {
            readbacks.forEach { it.close() }
            readbacks.clear()
            queue.cancel()
        } finally {
            end(cancelled = true)
        }
    }

    private fun end(cancelled: Boolean) {
        nv12?.close()
        playback.seek(timeBefore)
        playback.playing = playingBefore
        if (scene.replay === playback) scene.replay = replayBefore
        outcome = ReplayExportResult(video.file, framesDone, cancelled, warnings.toList())
    }

    private companion object {
        const val DEFAULT_BUDGET_MILLIS = 100L
        const val NANOS_PER_MILLI = 1_000_000L

        /** In flight at once, so reading one never waits for the GPU. */
        const val READBACKS = 3
    }
}
