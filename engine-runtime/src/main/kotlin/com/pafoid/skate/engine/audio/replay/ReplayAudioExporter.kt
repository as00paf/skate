package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import java.io.File
import kotlin.math.floor

/**
 * The export's time grid seen from audio: video frame `k` shows the replay at `inTime + k / fps` and owns the samples
 * from [sampleStart] (k) to [sampleStart] (k + 1). Sample starts are computed from the frame number, never summed, so
 * the remainder of `sampleRate / fps` is carried and audio never drifts from video: after `n` frames the audio holds
 * `floor(n * sampleRate / fps)` samples, within one sample of the video's `n / fps` seconds.
 */
class AudioTimeGrid(val fps: Int, val sampleRate: Int) {
    init {
        require(fps > 0 && sampleRate > 0) { "fps and sampleRate must be positive" }
    }

    fun sampleStart(frame: Long): Long = frame * sampleRate / fps

    fun samplesFor(frame: Long): Int = (sampleStart(frame + 1) - sampleStart(frame)).toInt()

    /** The replay time of [frame]. */
    fun timeOf(frame: Long, inTime: Double): Double = inTime + frame.toDouble() / fps

    /** Most samples one frame gets. */
    val maxSamplesPerFrame: Int get() = (sampleRate + fps - 1) / fps

    companion object {
        /** Frames in [inTime, outTime) at [fps] (the export's video frame count). */
        fun frameCount(inTime: Double, outTime: Double, fps: Int): Int =
            floor((outTime - inTime) * fps + FRAME_EPSILON).toInt().coerceAtLeast(0)

        private const val FRAME_EPSILON = 1e-6
    }
}

/**
 * What pass 1 renders: [frames] video frames at [fps] from [inTime] seconds of [buffer], whose audio track is
 * [track], written to [wav].
 */
data class AudioExportRequest(
    val buffer: ReplayBuffer,
    val track: AudioReplayTrack,
    val inTime: Double,
    val frames: Int,
    val fps: Int,
    val wav: File,
    val format: WavFormat = WavFormat.PCM16,
)

/** What pass 1 wrote: [frames] video frames' worth of audio, [samples] stereo frames at [sampleRate] in [file]. */
data class AudioExportResult(
    val file: File,
    val frames: Int,
    val samples: Long,
    val sampleRate: Int,
    val cancelled: Boolean = false,
) {
    val seconds: Double get() = samples.toDouble() / sampleRate
}

/**
 * Pass 1 of the replay export: steps the replay's audio track over the export grid and renders each frame's samples
 * through [mixer] (the game's mixer on a loopback device) into a WAV, without drawing anything. The replay is state,
 * so the video pass sees exactly the same events. The live output stays muted while it runs.
 */
class ReplayAudioExporter(private val mixer: OfflineAudioMixer, private val player: ReplayVoicePlayer) {

    /**
     * Renders [request]. [liveEngine], when given, is muted until this returns. [progress] gets the frames done and
     * the total after each frame; returning false cancels (the WAV is deleted). With no loopback device the WAV is
     * silence of the right length, so the video still gets an audio track that matches it.
     */
    fun export(
        request: AudioExportRequest,
        liveEngine: AudioEngine? = null,
        progress: (done: Int, total: Int) -> Boolean = { _, _ -> true },
    ): AudioExportResult {
        start(request, liveEngine).use { export ->
            while (export.framesDone < request.frames) {
                export.step(0)
                if (!progress(export.framesDone, request.frames)) break
            }
            return export.finish()
        }
    }

    /**
     * Begins [request] to render it in slices from a game loop: call [ReplayAudioExport.step] until it returns false,
     * then [ReplayAudioExport.finish]. [liveEngine], when given, is muted until then.
     */
    fun start(request: AudioExportRequest, liveEngine: AudioEngine? = null): ReplayAudioExport =
        ReplayAudioExport(mixer, player, request, liveEngine)

    companion object {
        /** An exporter whose voices play on [mixer]'s loopback engine. */
        fun on(mixer: OfflineAudioMixer): ReplayAudioExporter =
            ReplayAudioExporter(mixer, ReplayVoicePlayer(mixer.engine, mixer.logger))
    }
}

/** Pass 1 under way ([ReplayAudioExporter.start]). Closing it before every frame is rendered deletes the WAV. */
class ReplayAudioExport internal constructor(
    private val mixer: OfflineAudioMixer,
    private val player: ReplayVoicePlayer,
    private val request: AudioExportRequest,
    liveEngine: AudioEngine?,
) : AutoCloseable {
    private val grid = AudioTimeGrid(request.fps, mixer.sampleRate)
    private val samples = FloatArray(grid.maxSamplesPerFrame * 2)
    private val writer = WavWriter(request.wav, mixer.sampleRate, 2, request.format)
    private val mute = liveEngine?.muteOutput()
    private var opened = false
    private var closed = false

    /** Video frames whose sound is rendered. */
    var framesDone = 0
        private set

    /** Renders for about [budgetMillis], at least one frame. Returns whether frames are left. */
    fun step(budgetMillis: Long): Boolean {
        check(!closed) { "the audio export is finished" }
        if (!opened) {
            opened = true
            mixer.init()
        }
        val began = System.nanoTime()
        do {
            if (framesDone == request.frames) return false
            renderFrame(framesDone.toLong())
            framesDone++
        } while (System.nanoTime() - began < budgetMillis * NANOS_PER_MILLI)
        return framesDone < request.frames
    }

    /** Completes the WAV when every frame is rendered, else deletes it. */
    fun finish(): AudioExportResult {
        close()
        val cancelled = framesDone < request.frames
        return AudioExportResult(request.wav, request.frames, writer.frames, mixer.sampleRate, cancelled)
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            mixer.onContext { player.close() }
        } finally {
            mute?.close()
            writer.close()
        }
        if (framesDone < request.frames) request.wav.delete()
    }

    private fun renderFrame(frame: Long) {
        val track = request.track
        val heard = track.applyAt(request.buffer, grid.timeOf(frame, request.inTime))
        mixer.onContext {
            if (heard) player.sync(track.current, restart = frame == 0L) else player.stopAll()
        }
        val count = grid.samplesFor(frame)
        mixer.render(samples, count)
        writer.write(samples, count)
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
