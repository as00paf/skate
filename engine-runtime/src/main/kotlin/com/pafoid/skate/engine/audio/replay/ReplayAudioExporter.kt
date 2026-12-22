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
        val grid = AudioTimeGrid(request.fps, mixer.sampleRate)
        val samples = FloatArray(grid.maxSamplesPerFrame * 2)
        val mute = liveEngine?.muteOutput()
        var done = 0
        val writer = WavWriter(request.wav, mixer.sampleRate, 2, request.format)
        try {
            mixer.init()
            while (done < request.frames) {
                renderFrame(request, grid, done.toLong(), samples)
                writer.write(samples, grid.samplesFor(done.toLong()))
                done++
                if (!progress(done, request.frames)) break
            }
        } finally {
            mixer.onContext { player.close() }
            writer.close()
            mute?.close()
        }
        val cancelled = done < request.frames
        if (cancelled) request.wav.delete()
        return AudioExportResult(request.wav, request.frames, writer.frames, mixer.sampleRate, cancelled)
    }

    private fun renderFrame(request: AudioExportRequest, grid: AudioTimeGrid, frame: Long, out: FloatArray) {
        val track = request.track
        val heard = track.applyAt(request.buffer, grid.timeOf(frame, request.inTime))
        mixer.onContext {
            if (heard) player.sync(track.current, restart = frame == 0L) else player.stopAll()
        }
        mixer.render(out, grid.samplesFor(frame))
    }

    companion object {
        /** An exporter whose voices play on [mixer]'s loopback engine. */
        fun on(mixer: OfflineAudioMixer): ReplayAudioExporter =
            ReplayAudioExporter(mixer, ReplayVoicePlayer(mixer.engine, mixer.logger))
    }
}
