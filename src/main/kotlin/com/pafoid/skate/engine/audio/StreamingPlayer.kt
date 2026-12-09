package com.pafoid.skate.engine.audio

import org.lwjgl.stb.STBVorbis
import org.lwjgl.stb.STBVorbisInfo
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.IOException
import java.nio.ShortBuffer

/** Incremental PCM (16-bit interleaved) source. */
interface PcmStreamDecoder : AutoCloseable {
    val channels: Int
    val sampleRate: Int

    /** Fills [out] and returns the number of samples written (frames x channels); 0 at end of stream. */
    fun read(out: ShortArray): Int
    fun rewind()
}

/** The queue side of an audio source, abstracted from OpenAL for testing. */
interface StreamSink {
    fun createBuffers(count: Int): IntArray
    fun deleteBuffers(ids: IntArray)
    fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int)
    fun queue(bufferId: Int)

    /** Removes and returns the buffers the source has finished playing. */
    fun unqueueProcessed(): IntArray
    fun queuedCount(): Int
    fun isStopped(): Boolean
    fun play()
}

/**
 * Keeps a small ring of buffers queued on a source so long music is never fully decoded:
 * memory use is bounded by `bufferCount * chunkSamples`.
 *
 * With a [loopRegion] (AUD-14) a looping stream plays from the start once, then repeats the region; when it is not
 * looping the region is ignored and the stream plays to its end.
 */
class StreamingPlayer(
    private val decoder: PcmStreamDecoder,
    private val sink: StreamSink,
    var looping: Boolean = false,
    bufferCount: Int = 4,
    chunkSamples: Int = 32768,
    private val loopRegion: LoopFrames? = null,
) : AutoCloseable {
    private val chunk = ShortArray(chunkSamples - chunkSamples % decoder.channels)
    private val bufferIds = sink.createBuffers(bufferCount)
    private var endOfStream = false
    private var closed = false

    /** Frames read from the decoder since its last rewind. */
    private var position = 0L

    var paused = false

    val isFinished: Boolean get() = endOfStream && sink.queuedCount() == 0

    fun start() {
        bufferIds.forEach { fill(it) }
        sink.play()
    }

    /** Refills processed buffers, and restarts the source after an underrun. */
    fun update() {
        if (closed) return
        sink.unqueueProcessed().forEach { fill(it) }
        if (!paused && sink.queuedCount() > 0 && sink.isStopped()) sink.play()
    }

    private fun fill(bufferId: Int) {
        var n = if (endOfStream) 0 else readChunk()
        if (n == 0 && !endOfStream && looping) {
            seekLoopStart()
            n = readChunk()
        }
        if (n == 0) {
            endOfStream = true
            return
        }
        sink.upload(bufferId, chunk, n, decoder.channels, decoder.sampleRate)
        sink.queue(bufferId)
    }

    /** Reads the next chunk; while looping, never past the end of the loop region. */
    private fun readChunk(): Int {
        val channels = decoder.channels
        val end = if (looping) loopRegion?.end ?: Long.MAX_VALUE else Long.MAX_VALUE
        if (position >= end) return 0
        var n = decoder.read(chunk)
        if (position + n / channels > end) n = ((end - position) * channels).toInt()
        position += n / channels
        return n
    }

    /** Rewinds to the loop start (the file start without a region, or when the region starts past the end). */
    private fun seekLoopStart() {
        decoder.rewind()
        position = 0
        val start = loopRegion?.start ?: 0L
        val channels = decoder.channels
        while (position < start) {
            val frames = minOf(start - position, (chunk.size / channels).toLong()).toInt()
            val n = decoder.read(if (frames * channels == chunk.size) chunk else ShortArray(frames * channels))
            if (n == 0) {
                decoder.rewind()
                position = 0
                return
            }
            position += n / channels
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        sink.unqueueProcessed()
        sink.deleteBuffers(bufferIds)
        decoder.close()
    }
}

/**
 * Ogg Vorbis through LWJGL's stb_vorbis (desktop). Its native scratch memory comes from [NativeMemory] (TLG-12 §6),
 * and the sample buffer is kept between [read]s, grown when a larger [read] asks for more.
 */
class StbVorbisDecoder(path: String) : PcmStreamDecoder {
    private val handle: Long
    override val channels: Int
    override val sampleRate: Int
    private var samples: ShortBuffer? = null

    init {
        val error = NativeMemory.allocInts(1)
        val infoMemory = NativeMemory.calloc(STBVorbisInfo.SIZEOF)
        try {
            error.put(0, 0)
            handle = STBVorbis.stb_vorbis_open_filename(path, error, null)
            if (handle == 0L) throw IOException("stb_vorbis failed to open '$path' (error ${error.get(0)})")
            val info = STBVorbisInfo(infoMemory)
            STBVorbis.stb_vorbis_get_info(handle, info)
            channels = info.channels()
            sampleRate = info.sample_rate()
        } finally {
            NativeMemory.free(error)
            NativeMemory.free(infoMemory)
        }
    }

    override fun read(out: ShortArray): Int {
        val buffer = sampleBuffer(out.size)
        val frames = STBVorbis.stb_vorbis_get_samples_short_interleaved(handle, channels, buffer)
        val count = frames * channels
        buffer.get(out, 0, count)
        return count
    }

    /** The kept sample buffer, [size] samples long (its limit), reallocated only when it is too small. */
    private fun sampleBuffer(size: Int): ShortBuffer {
        val kept = samples
        val buffer = if (kept != null && kept.capacity() >= size) kept else {
            NativeMemory.free(kept)
            NativeMemory.allocShorts(size).also { samples = it }
        }
        buffer.clear().limit(size)
        return buffer
    }

    override fun rewind() {
        STBVorbis.stb_vorbis_seek_start(handle)
    }

    override fun close() {
        STBVorbis.stb_vorbis_close(handle)
        NativeMemory.free(samples)
        samples = null
    }
}
