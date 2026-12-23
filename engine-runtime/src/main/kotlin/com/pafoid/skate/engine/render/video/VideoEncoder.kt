package com.pafoid.skate.engine.render.video

import java.io.File
import java.nio.ByteBuffer
import java.util.ServiceLoader

/**
 * One video to encode: [width] x [height] pixels (both even, as 4:2:0 video needs) at a constant [fps], written to
 * [file]. [audio] is a finished 16-bit PCM WAV that starts with the first frame and lasts as long as the video; null
 * for a silent video. An encoder that takes no bit rate ignores [videoBitsPerSecond] and [audioBitsPerSecond].
 */
data class VideoSpec(
    val width: Int,
    val height: Int,
    val fps: Int,
    val file: File,
    val audio: File? = null,
    val videoBitsPerSecond: Int = VideoPreset.SHARE.videoBitsPerSecond,
    val audioBitsPerSecond: Int = VideoPreset.SHARE.audioBitsPerSecond,
) {
    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) {
            "a video's width and height must be even, was $width x $height"
        }
        require(fps > 0) { "fps must be positive, was $fps" }
    }
}

/** The export qualities a player picks from. */
enum class VideoPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitsPerSecond: Int,
    val audioBitsPerSecond: Int,
) {
    SHARE(1920, 1080, 30, 12_000_000, 192_000),
    SMOOTH(1920, 1080, 60, 20_000_000, 192_000),
    SMALL(1280, 720, 30, 6_000_000, 128_000);

    fun spec(file: File, audio: File? = null): VideoSpec =
        VideoSpec(width, height, fps, file, audio, videoBitsPerSecond, audioBitsPerSecond)
}

/**
 * Writes one video file: [open], [writeFrame] for each frame in order, then [finish] or [cancel]. All calls come from
 * one thread, not the main one, so they may block. A call that fails throws; [cancel] then cleans up.
 */
interface VideoEncoder {
    /** Extension of the files it writes, without the dot; the caller names [VideoSpec.file] with it. */
    val fileExtension: String

    fun open(spec: VideoSpec)

    /** The next frame: RGBA8, `width * height * 4` bytes from [rgba]'s position, top row first, opaque. */
    fun writeFrame(rgba: ByteBuffer)

    /** Completes the file. */
    fun finish()

    /** Stops and deletes the unfinished file; does nothing when not open. */
    fun cancel()
}

/** The platform's video encoders. */
object VideoEncoders {
    /**
     * A new encoder for one video: the first registered [VideoEncoderProvider]'s that works on this machine, else
     * [MjpegAviEncoder]; null when this platform has none.
     */
    fun create(): VideoEncoder? = select(providers) ?: jpeg?.let(::MjpegAviEncoder)

    internal fun select(providers: List<VideoEncoderProvider>): VideoEncoder? =
        providers.firstNotNullOfOrNull(VideoEncoderProvider::create)

    private val providers: List<VideoEncoderProvider> by lazy {
        ServiceLoader.load(VideoEncoderProvider::class.java, VideoEncoders::class.java.classLoader).toList()
    }

    private val jpeg: JpegEncoder? by lazy {
        ServiceLoader.load(JpegEncoder::class.java, VideoEncoders::class.java.classLoader).firstOrNull()
    }
}

/** A platform's own video encoder, registered as a `java.util.ServiceLoader` service. */
fun interface VideoEncoderProvider {
    /** A new encoder for one video, or null when this machine cannot run it. */
    fun create(): VideoEncoder?
}

/** The platform's JPEG compressor, registered as a `java.util.ServiceLoader` service. */
fun interface JpegEncoder {
    /**
     * [rgba] (RGBA8 from its position, top row first, alpha ignored) as a JPEG file's bytes; [quality] is 1 to 100.
     * Throws [java.io.IOException] when it fails.
     */
    fun encode(rgba: ByteBuffer, width: Int, height: Int, quality: Int): ByteArray
}
