package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.replay.AudioExportRequest
import com.pafoid.skate.engine.audio.replay.AudioReplayTrack
import com.pafoid.skate.engine.audio.replay.OfflineAudioMixer
import com.pafoid.skate.engine.audio.replay.ReplayAudioExport
import com.pafoid.skate.engine.audio.replay.ReplayAudioExporter
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.replay.ReplayExport
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.replay.ReplayExporter
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoEncoders
import java.io.File

/** One pass of a video export, rendered in slices so the game keeps drawing its window. */
interface ReplayPass {
    /** 0 to 1. */
    val progress: Float

    /**
     * Works for about [budgetMillis], or returns at once while its encoder is busy. Returns whether work is left; the
     * file is complete once it returns false.
     */
    fun step(budgetMillis: Long): Boolean

    /** Stops and deletes the pass's file; does nothing once the pass is complete. */
    fun cancel()
}

/** What renders a [ReplayVideoExport]'s sound and picture. */
interface ReplayVideoPasses {
    /** False when this machine cannot export a video (no encoder, or a graphics backend that cannot read frames). */
    val isAvailable: Boolean

    /** A new encoder for one video. Slow the first time, and called off the main thread. */
    fun encoder(): VideoEncoder

    /** The clip's sound track into [wav]; null when the replay recorded no sound. */
    fun sound(request: ReplayExportRequest, wav: File): ReplayPass?

    fun video(request: ReplayExportRequest, encoder: VideoEncoder): ReplayPass
}

/** Renders with [engine]: its mixer on a loopback device, then its renderer. */
class EngineReplayPasses(private val engine: Engine) : ReplayVideoPasses {
    override val isAvailable: Boolean
        get() = !engine.headless && engine.device.caps.asyncReadback && VideoEncoders.isAvailable

    override fun encoder(): VideoEncoder = checkNotNull(VideoEncoders.create()) { "this platform has no video encoder" }

    override fun sound(request: ReplayExportRequest, wav: File): ReplayPass? {
        val playback = request.playback
        val track = playback.buffer.tracks.firstNotNullOfOrNull { it as? AudioReplayTrack } ?: return null
        val sound = AudioExportRequest(playback.buffer, track, playback.inMark, request.frames, request.video.fps, wav)
        val mixer = OfflineAudioMixer(AudioDevices.default, engine.logger)
        return SoundPass(mixer, ReplayAudioExporter.on(mixer).start(sound, engine.audioEngine), request.frames)
    }

    override fun video(request: ReplayExportRequest, encoder: VideoEncoder): ReplayPass =
        VideoPass(ReplayExporter(engine).start(request, encoder))
}

private class SoundPass(
    private val mixer: OfflineAudioMixer,
    private val export: ReplayAudioExport,
    private val frames: Int,
) : ReplayPass {
    override val progress: Float get() = export.framesDone.toFloat() / frames

    override fun step(budgetMillis: Long): Boolean {
        val more = export.step(budgetMillis)
        if (!more) cancel()
        return more
    }

    override fun cancel() {
        try {
            export.close()
        } finally {
            mixer.close()
        }
    }
}

private class VideoPass(private val export: ReplayExport) : ReplayPass {
    override val progress: Float get() = export.framesDone.toFloat() / export.totalFrames

    override fun step(budgetMillis: Long): Boolean = export.step(budgetMillis, waitForEncoder = false)

    override fun cancel() = export.cancel()
}
