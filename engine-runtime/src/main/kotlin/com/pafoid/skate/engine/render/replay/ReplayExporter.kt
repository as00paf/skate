package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.audio.replay.AudioTimeGrid
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.video.Nv12Converter
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoFrameFormat
import com.pafoid.skate.engine.render.video.VideoSpec
import java.io.File

/**
 * What to export: [playback] from its in mark to its out mark as the video [video] describes. [camera] films it:
 * [CaptureCamera.Game] is the camera the replay is being watched through, [CaptureCamera.Replay] the recorded one.
 * [ui] draws the game UI into the video.
 */
data class ReplayExportRequest(
    val playback: ReplayPlayback,
    val video: VideoSpec,
    val camera: CaptureCamera = CaptureCamera.Game,
    val ui: Boolean = false,
) {
    /** Frames the video gets. An audio pass for [VideoSpec.audio] renders as many, from the same in mark. */
    val frames: Int get() = AudioTimeGrid.frameCount(playback.inMark, playback.outMark, video.fps)
}

/**
 * A finished or cancelled export. [file] is the request's [VideoSpec.file], and a cancelled export has deleted it. When
 * that file came from a [com.pafoid.skate.engine.assets.video.VideoOutput] it is still the unpublished `.part` file:
 * `VideoOutput.publish()` renames it and gives the video's real name. [warnings] names what may look wrong in it.
 */
data class ReplayExportResult(
    val file: File,
    val frames: Int,
    val cancelled: Boolean,
    val warnings: List<String> = emptyList(),
)

/**
 * Renders a replay to a video file, offline: frame `k` shows the replay at exactly `in + k / fps`, however long it
 * takes to draw, so a slow machine writes the same video as a fast one and no frame is dropped.
 *
 * Call it on the main thread, between two engine updates, with the current scene in Play. [export] blocks until done
 * and reports progress about ten times a second; [start] returns the export to step from a game loop instead. The
 * scene, the framebuffer size and the playback come back as they were.
 *
 * To export sound, render the WAV first (`ReplayAudioExporter`, with [ReplayExportRequest.frames] frames) and pass it
 * as [VideoSpec.audio].
 */
class ReplayExporter(private val engine: Engine, private val device: () -> RhiDevice = RhiContext::require) {
    /**
     * Begins an export with [encoder]. Throws [UnsupportedOperationException] on a graphics backend that cannot read
     * frames back asynchronously, [IllegalArgumentException] for a request that cannot be exported and
     * [IllegalStateException] when no scene is playing.
     */
    fun start(request: ReplayExportRequest, encoder: VideoEncoder): ReplayExport {
        val rhi = device()
        if (!rhi.caps.asyncReadback) {
            throw UnsupportedOperationException("Video export is not available on ${rhi.caps.backend} yet")
        }
        val (width, height) = request.video
        val limit = rhi.caps.maxTextureSize
        val rows = if (encoder.frameFormat == VideoFrameFormat.NV12) Nv12Converter.pictureRows(height) else height
        require(maxOf(width, rows) <= limit) { "a $width x $height video is larger than this GPU's $limit limit" }
        require(request.frames > 0) { "the replay between the marks is shorter than one video frame" }
        val scene = checkNotNull(engine.sceneManager.currentScene) { "no scene is loaded" }
        check(scene.isRunning) { "the scene must be in Play to replay it" }
        checkNotNull(engine.systemManager.getSystem<ReplayPlayer>()) { "the engine has no ReplayPlayer system" }
        return ReplayExport(engine, rhi, scene, request, encoder)
    }

    /**
     * Exports [request] and returns when the file is complete. [progress] gets the frames rendered and the total;
     * returning false cancels. A failure deletes the file and throws.
     */
    fun export(
        request: ReplayExportRequest,
        encoder: VideoEncoder,
        progress: (done: Int, total: Int) -> Boolean = { _, _ -> true },
    ): ReplayExportResult {
        val export = start(request, encoder)
        while (export.step()) if (!progress(export.framesDone, export.totalFrames)) export.cancel()
        if (!export.result.cancelled) progress(export.framesDone, export.totalFrames)
        return export.result
    }
}
