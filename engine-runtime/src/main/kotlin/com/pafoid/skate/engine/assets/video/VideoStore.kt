package com.pafoid.skate.engine.assets.video

import com.pafoid.skate.engine.render.video.VideoPreset
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.URI

/**
 * A video about to be exported: [frames] frames at [preset]'s quality, of the scene named [scene].
 * [extension] is the encoder's `fileExtension` and [estimatedBytes] its estimate of the file's size.
 */
data class VideoRequest(
    val scene: String,
    val extension: String,
    val preset: VideoPreset,
    val frames: Int,
    val estimatedBytes: Long = preset.bytesAtBitRate(frames),
) {
    init {
        require(VIDEO_EXTENSION.matches(extension)) { "Invalid video file extension '$extension'" }
        require(frames > 0) { "a video needs at least one frame, was $frames" }
    }
}

/** Where this platform keeps the videos a game exports. All calls touch the disk: make them off the main thread. */
interface VideoStore {
    /**
     * Reserves a name and the files for one video. Throws [NotEnoughSpaceException] when the disk cannot hold it, and
     * another [IOException] when the folder cannot be written.
     */
    fun begin(request: VideoRequest): VideoOutput

    /**
     * Deletes what exports that crashed left behind, never the files of one still running, in this process or another.
     * Call it when the game starts; [begin] also does it.
     */
    fun deleteLeftovers()
}

/**
 * One video being written. Encode into [file], then [publish] it. [close] without [publish] deletes everything, so a
 * `use` block leaves nothing behind when the export fails or is cancelled.
 */
interface VideoOutput : Closeable {
    /** What the encoder writes. Its name does not end in the video's extension until the video is published. */
    val file: File

    /** For the finished sound track the encoder reads; deleted with the export. Not created here. */
    val audio: File

    /** Gives the finished video its real name. The encoder must have closed [file]. */
    fun publish(): PublishedVideo
}

/** A finished video: [name] to show the player, [uri] to open or share it (a `file:` URI on desktop). */
data class PublishedVideo(val name: String, val uri: URI)

/** [folder]'s disk has [freeBytes] left, and the export needs [neededBytes]. */
class NotEnoughSpaceException(val folder: File, val neededBytes: Long, val freeBytes: Long) : IOException(
    "Not enough disk space in $folder: the video needs about ${megabytesUp(neededBytes)} MB " +
        "and ${freeBytes / BYTES_PER_MEGABYTE} MB is free",
)

private const val BYTES_PER_MEGABYTE = 1_000_000L

private fun megabytesUp(bytes: Long) = (bytes + BYTES_PER_MEGABYTE - 1) / BYTES_PER_MEGABYTE
