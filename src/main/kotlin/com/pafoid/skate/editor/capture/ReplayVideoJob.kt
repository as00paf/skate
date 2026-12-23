package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.EnginePlayWorld
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.ReplayPhase
import com.pafoid.skate.editor.operations.ReplayProgress
import com.pafoid.skate.editor.operations.ReplayRange
import com.pafoid.skate.editor.operations.ReplayVideoCamera
import com.pafoid.skate.editor.operations.ReplayVideoOutcome
import com.pafoid.skate.editor.operations.ReplayVideoRequest
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.audio.AudioDevices
import com.pafoid.skate.engine.audio.replay.AudioExportRequest
import com.pafoid.skate.engine.audio.replay.AudioReplayTrack
import com.pafoid.skate.engine.audio.replay.OfflineAudioMixer
import com.pafoid.skate.engine.audio.replay.ReplayAudioExporter
import com.pafoid.skate.engine.audio.replay.ReplayVoicePlayer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.gameplay.replay.CameraTrack
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.capture.CaptureCamera
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.replay.ReplayExportResult
import com.pafoid.skate.engine.render.replay.ReplayExporter
import java.io.File
import java.io.IOException
import java.util.Locale

internal class ReplayVideoJob(
    private val engine: Engine,
    private val request: ReplayVideoRequest,
    private val progress: ReplayProgress,
) {
    private val slack = 2.0 * request.dt
    private val warnings = ArrayList<String>()

    private class Exported(val range: ReplayRange, val result: ReplayExportResult)

    fun run(frameWatch: (Scene) -> (Int) -> Unit): ReplayVideoOutcome {
        engine.resizeFrameBuffer(request.video.width, request.video.height)
        engine.renderer.capture = CaptureView(CaptureCamera.Game, request.ui)
        try {
            var seconds = ReplayBufferSize.first(request.range)
            while (true) play(seconds, frameWatch) { larger -> seconds = larger }?.let { return it }
        } finally {
            engine.systemManager.getSystem<SceneReplaySystem>()?.destroy()
        }
    }

    private fun play(
        seconds: Float,
        frameWatch: (Scene) -> (Int) -> Unit,
        playAgain: (Float) -> Unit,
    ): ReplayVideoOutcome? {
        val scene = EnginePlayWorld.load(engine, request.sceneName, request.snapshot) { recordInto(it, seconds) }
        val afterFrame = frameWatch(scene)
        val world = EnginePlayWorld(engine, scene)
        world.settle()
        world.waitForScripts()
        var exported: Exported? = null
        val run = ScenePlayer(request.dt, request.timeline)
            .play(SoundingWorld(world, engine), request.frames) { frame ->
                afterFrame(frame)
                if (frame > 0) progress.report(ReplayPhase.PLAY, frame, request.frames)
                if (frame == request.frames) {
                    world.input?.stopTimeline()
                    val larger = droppedTo()?.let { ReplayBufferSize.next(seconds, it, request.range) }
                    if (larger == null) exported = export() else playAgain(larger)
                }
            }
        return exported?.let { video ->
            ReplayVideoOutcome(
                run,
                video.result.file,
                video.range,
                video.result.frames,
                errors = emptyList(),
                warnings = warnings + video.result.warnings,
            )
        }
    }

    private fun droppedTo(): Double? {
        val recorder = engine.systemManager.getSystem<SceneReplaySystem>()?.recorder ?: return null
        val playedOn = recorder.recordedTime >= request.range.end - slack
        val buffer = recorder.buffer
        val dropped = playedOn && !buffer.isEmpty && buffer.startTime > request.range.start + slack
        return if (dropped) buffer.endTime - buffer.startTime else null
    }

    private fun export(): Exported {
        val playback = playback()
        val range = ReplayRange(playback.inMark, playback.outMark)
        val camera = when (request.camera) {
            ReplayVideoCamera.GAME -> CaptureCamera.Game
            ReplayVideoCamera.RECORDED ->
                playback.buffer.tracks.firstNotNullOfOrNull { it as? CameraTrack }?.let(CaptureCamera::Replay)
                    ?: CaptureCamera.Game
        }
        val silent = ReplayExportRequest(playback, request.video, camera, request.ui)
        if (silent.frames == 0) throw OpFailure("The recorded range is shorter than one video frame")
        val wav = if (request.sound) File.createTempFile("skate-replay", ".wav") else null
        try {
            wav?.let { renderSound(playback, silent.frames, it) }
            val sounding = silent.copy(video = request.video.copy(audio = wav))
            return Exported(range, exportVideo(sounding))
        } finally {
            wav?.delete()
        }
    }

    private fun playback(): ReplayPlayback {
        val name = engine.sceneManager.currentScene?.name
        val playback = engine.systemManager.getSystem<SceneReplaySystem>()?.playback()
            ?: throw OpFailure("Nothing was recorded: the run ended in scene '$name', which records no replay")
        val wanted = request.range
        val held = "%.2f to %.2f s".format(Locale.ROOT, playback.startTime, playback.endTime)
        if (wanted.start > playback.endTime) {
            throw OpFailure("The recording holds only $held of play: $GAP_CAUSE")
        }
        if (playback.startTime > wanted.start + slack || playback.endTime < wanted.end - slack) {
            warnings += "The recording holds only $held of play, so the video is shorter than asked: $GAP_CAUSE"
        }
        playback.outMark = wanted.end
        playback.inMark = wanted.start
        return playback
    }

    private fun renderSound(playback: ReplayPlayback, frames: Int, wav: File) {
        val track = playback.buffer.tracks.firstNotNullOfOrNull { it as? AudioReplayTrack }
            ?: throw OpFailure("The recording has no sound track: export with sound false")
        OfflineAudioMixer(AudioDevices.default, engine.logger).use { mixer ->
            val exporter = ReplayAudioExporter(mixer, ReplayVoicePlayer(mixer.engine, engine.logger))
            val sound = AudioExportRequest(playback.buffer, track, playback.inMark, frames, request.video.fps, wav)
            exporter.export(sound, engine.audioEngine) { done, total ->
                progress.report(ReplayPhase.SOUND, done, total)
                true
            }
            if (!mixer.isOpen) warnings += "No OpenAL loopback device here: the video's sound is silence"
        }
    }

    private fun exportVideo(video: ReplayExportRequest): ReplayExportResult = try {
        ReplayExporter(engine).export(video, request.encoder) { done, total ->
            progress.report(ReplayPhase.VIDEO, done, total)
            true
        }
    } catch (e: UnsupportedOperationException) {
        throw failure(e)
    } catch (e: IllegalArgumentException) {
        throw failure(e)
    } catch (e: IOException) {
        throw failure(e)
    }

    private fun failure(cause: Exception) = OpFailure("The video was not exported: ${cause.message}")

    private fun recordInto(copy: Scene, seconds: Float) {
        val replay = copy.getComponent<ReplayComponent>() ?: ReplayComponent().also { copy.addComponent(it) }
        replay.enabled = true
        replay.seconds = seconds
        replay.recordRate = maxOf(replay.recordRate, request.video.fps.toFloat())
    }

    private companion object {
        const val GAP_CAUSE = "time while the game is paused is not recorded, a restart or a scene load " +
            "starts a new recording, and a very busy scene keeps less"
    }
}

internal object ReplayBufferSize {
    private const val MARGIN_SECONDS = 1.0
    private const val HEADROOM = 1.25
    const val MAX_SECONDS = 600f

    fun first(range: ReplayRange): Float = (range.seconds + MARGIN_SECONDS).toFloat()

    fun next(seconds: Float, held: Double, range: ReplayRange): Float? {
        val shortfall = (range.seconds + MARGIN_SECONDS) / held.coerceAtLeast(MIN_HELD_SECONDS)
        val wanted = (seconds * maxOf(shortfall, 1.0) * HEADROOM).toFloat().coerceAtMost(MAX_SECONDS)
        return wanted.takeIf { it > seconds }
    }

    private const val MIN_HELD_SECONDS = 0.05
}
