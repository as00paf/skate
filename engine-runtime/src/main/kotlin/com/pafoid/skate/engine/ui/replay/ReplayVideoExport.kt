package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.assets.video.NotEnoughSpaceException
import com.pafoid.skate.engine.assets.video.PublishedVideo
import com.pafoid.skate.engine.assets.video.VideoOutput
import com.pafoid.skate.engine.assets.video.VideoRequest
import com.pafoid.skate.engine.assets.video.VideoStore
import com.pafoid.skate.engine.audio.replay.AudioTimeGrid
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.render.replay.ReplayExportRequest
import com.pafoid.skate.engine.render.video.VideoEncoder
import com.pafoid.skate.engine.render.video.VideoPreset
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * The part of [playback] to export, from [start] to [end] seconds of its recording, filmed by the camera the replay is
 * watched through. [scene] names the file; [hud] draws the game's UI into the video.
 */
data class ReplayClip(
    val playback: ReplayPlayback,
    val start: Double,
    val end: Double,
    val scene: String,
    val hud: Boolean,
)

enum class ReplayVideoStage { PREPARING, SOUND, PICTURE, SAVING }

/** Why an export stopped. */
sealed interface ReplayVideoFailure {
    /** The disk cannot hold the video: it needs [neededBytes] and [freeBytes] are left. */
    data class NotEnoughSpace(val neededBytes: Long, val freeBytes: Long) : ReplayVideoFailure

    /** The disk filled up while the video was written. */
    data object DiskFull : ReplayVideoFailure

    /** Anything else; the game's log has the details. */
    data object Other : ReplayVideoFailure
}

sealed interface ReplayVideoState {
    /** Nothing started yet, or the last export was cancelled. */
    data object Idle : ReplayVideoState

    /** [progress] is 0 to 1 over the whole export. */
    data class Running(val stage: ReplayVideoStage, val progress: Float) : ReplayVideoState

    data class Saved(val video: PublishedVideo) : ReplayVideoState

    data class Failed(val reason: ReplayVideoFailure) : ReplayVideoState
}

/**
 * Exports a clip of a replay to a video in the player's videos folder while the game keeps running: the engine calls
 * [beforeFrame] at the start of each update, which renders a slice of the sound, then of the picture. Everything on
 * disk but the encoder's own writing happens on a thread of its own. A cancelled, failed or closed export leaves no
 * file.
 *
 * Main thread only.
 */
class ReplayVideoExport(
    private val passes: ReplayVideoPasses,
    private val isWatched: (ReplayPlayback) -> Boolean,
    private val log: (String, Throwable) -> Unit,
    private val disk: ExecutorService = diskThread(),
    private val freeSpace: (File) -> Long = File::getUsableSpace,
) : AutoCloseable {
    /**
     * Where the game keeps its videos; null while there is no game to name the folder after, or on a platform without
     * a videos folder. Setting it deletes what exports that crashed left behind.
     */
    var store: VideoStore? = null
        set(value) {
            field = value
            if (value != null) disk.execute { deleteLeftovers(value) }
        }

    /** Shows a finished video in the system's file browser; null where there is none. */
    var showInFolder: ((URI) -> Unit)? = null

    /** Milliseconds an export works for in each engine update, at least one video frame. Less is smoother. */
    var sliceMillis = DEFAULT_SLICE_MILLIS

    val isAvailable: Boolean get() = store != null && passes.isAvailable

    var state: ReplayVideoState = ReplayVideoState.Idle
        private set

    val isRunning: Boolean get() = job != null

    /** True while the export updates the engine to render its own frames, which are not the player's. */
    var isRendering = false
        private set

    private var job: ReplayVideoJob? = null
    private var cancelRequested = false

    /** Begins the export of [clip]. Does nothing while another one runs. */
    fun start(clip: ReplayClip, preset: VideoPreset) {
        if (isRunning) return
        val target = checkNotNull(store) { "no video store: check isAvailable first" }
        cancelRequested = false
        state = ReplayVideoState.Running(ReplayVideoStage.PREPARING, 0f)
        attempt { job = ReplayVideoJob(clip, preset, passes, target, disk, freeSpace) }
    }

    /** Stops the export and deletes its files. One that is already being saved is saved. */
    fun cancel() {
        if (isRunning) cancelRequested = true
        if (!isRendering) stopIfCancelled()
    }

    /**
     * Continues the export before the engine's frame of [dt] seconds. Returns the time step for that frame: 0 during
     * an export, so nothing moves between two of the video's frames.
     */
    fun beforeFrame(dt: Float): Float {
        val current = job.takeUnless { isRendering } ?: return dt
        if (!isWatched(current.clip.playback)) cancelRequested = true
        if (!stopIfCancelled()) attempt { advance(current) }
        stopIfCancelled()
        return 0f
    }

    private fun advance(current: ReplayVideoJob) {
        isRendering = true
        val saved = try {
            current.step(sliceMillis)
        } finally {
            isRendering = false
        }
        state = ReplayVideoState.Running(current.stage, current.progress)
        if (saved != null) {
            job = null
            state = ReplayVideoState.Saved(saved)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun attempt(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            val cause = causeOf(e)
            log("The replay video could not be exported", cause)
            val diskFull = job?.diskIsFull == true
            stop()
            state = ReplayVideoState.Failed(reasonOf(cause, diskFull))
        }
    }

    private fun stopIfCancelled(): Boolean {
        val stopped = cancelRequested && job?.stage != ReplayVideoStage.SAVING
        if (stopped) stop()
        return stopped
    }

    @Suppress("TooGenericExceptionCaught")
    private fun stop() {
        val current = job
        job = null
        cancelRequested = false
        state = ReplayVideoState.Idle
        try {
            current?.abandon()
        } catch (e: Exception) {
            log("The unfinished replay video could not be stopped cleanly", e)
        }
    }

    private fun deleteLeftovers(target: VideoStore) {
        try {
            target.deleteLeftovers()
        } catch (e: IOException) {
            log("Unfinished replay videos could not be deleted", e)
        }
    }

    /** Stops a running export, with its files deleted when this returns. The graphics device must still be alive. */
    override fun close() {
        if (isRunning) stop()
        disk.shutdown()
        disk.awaitTermination(CLOSE_SECONDS, TimeUnit.SECONDS)
    }
}

private const val CLOSE_SECONDS = 10L
private const val DEFAULT_SLICE_MILLIS = 50L

private fun diskThread(): ExecutorService =
    Executors.newSingleThreadExecutor { r -> Thread(r, "replay-video-files").apply { isDaemon = true } }

private fun causeOf(e: Throwable): Throwable = if (e is ExecutionException) e.cause ?: e else e

private fun reasonOf(cause: Throwable, diskFull: Boolean): ReplayVideoFailure = when {
    cause is NotEnoughSpaceException -> ReplayVideoFailure.NotEnoughSpace(cause.neededBytes, cause.freeBytes)
    cause is IOException && diskFull -> ReplayVideoFailure.DiskFull
    else -> ReplayVideoFailure.Other
}

internal class ReplayVideoJob(
    val clip: ReplayClip,
    private val preset: VideoPreset,
    private val passes: ReplayVideoPasses,
    store: VideoStore,
    private val disk: ExecutorService,
    private val freeSpace: (File) -> Long,
) {
    private val playback = clip.playback
    private val watchedTime = playback.time
    private class Reserved(val encoder: VideoEncoder, val output: VideoOutput)

    private val reserved: Future<Reserved>
    private var output: VideoOutput? = null
    private var pass: ReplayPass? = null
    private var published: Future<PublishedVideo>? = null

    var stage = ReplayVideoStage.PREPARING
        private set

    var diskIsFull = false
        private set

    init {
        val frames = AudioTimeGrid.frameCount(clip.start, clip.end, preset.fps)
        reserved = disk.submit<Reserved> {
            val encoder = passes.encoder()
            val bytes = encoder.estimatedBytes(preset, frames)
            Reserved(encoder, store.begin(VideoRequest(clip.scene, encoder.fileExtension, preset, frames, bytes)))
        }
        playback.playing = false
        playback.outMark = playback.startTime + clip.end
        playback.inMark = playback.startTime + clip.start
        playback.seek(playback.inMark)
    }

    val progress: Float
        get() = when (stage) {
            ReplayVideoStage.PREPARING -> 0f
            ReplayVideoStage.SOUND -> SOUND_SHARE * (pass?.progress ?: 0f)
            ReplayVideoStage.PICTURE -> SOUND_SHARE + (1f - SOUND_SHARE) * (pass?.progress ?: 0f)
            ReplayVideoStage.SAVING -> 1f
        }

    fun step(budgetMillis: Long): PublishedVideo? {
        when (stage) {
            ReplayVideoStage.PREPARING -> if (reserved.isDone) startSound(reserved.get().output)
            ReplayVideoStage.SOUND -> if (!render(budgetMillis)) startPicture(withSound = true)
            ReplayVideoStage.PICTURE -> if (!render(budgetMillis)) save()
            ReplayVideoStage.SAVING -> return published?.takeIf { it.isDone }?.get()?.also { restorePlayback() }
        }
        return null
    }

    private fun render(budgetMillis: Long): Boolean {
        val files = checkNotNull(output)
        diskIsFull = listOf(files.file, files.audio).any { file ->
            file.absoluteFile.parentFile?.let { freeSpace(it) < ALMOST_FULL_BYTES } == true
        }
        return checkNotNull(pass).step(budgetMillis)
    }

    private fun startSound(files: VideoOutput) {
        output = files
        pass = passes.sound(request(files, withSound = false), files.audio)
        if (pass == null) startPicture(withSound = false) else stage = ReplayVideoStage.SOUND
    }

    private fun startPicture(withSound: Boolean) {
        pass = null
        pass = passes.video(request(checkNotNull(output), withSound), reserved.get().encoder)
        stage = ReplayVideoStage.PICTURE
    }

    private fun request(files: VideoOutput, withSound: Boolean) =
        ReplayExportRequest(playback, preset.spec(files.file, files.audio.takeIf { withSound }), ui = clip.hud)

    private fun save() {
        val files = checkNotNull(output)
        pass = null
        published = disk.submit<PublishedVideo> { files.use { it.publish() } }
        stage = ReplayVideoStage.SAVING
    }

    fun abandon() {
        try {
            pass?.cancel()
        } finally {
            disk.execute { runCatching { reserved.get() }.getOrNull()?.output?.close() }
            restorePlayback()
        }
    }

    private fun restorePlayback() {
        playback.inMark = playback.startTime
        playback.outMark = playback.endTime
        playback.seek(watchedTime)
        playback.playing = false
    }

    private companion object {
        const val SOUND_SHARE = 0.1f
        const val ALMOST_FULL_BYTES = 64_000_000L
    }
}
