package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.platform.memory.NativeMemory
import org.lwjgl.stb.STBVorbis
import org.lwjgl.stb.STBVorbisInfo
import java.io.IOException
import java.nio.ShortBuffer

/** The queue side of an audio source, abstracted from OpenAL for testing. */
interface StreamSink {
    fun createBuffers(count: Int): IntArray
    fun deleteBuffers(ids: IntArray)
    fun upload(bufferId: Int, pcm: ShortArray, sampleCount: Int, channels: Int, sampleRate: Int)
    fun queue(bufferId: Int)

    fun unqueueProcessed(): IntArray
    fun queuedCount(): Int
    fun isStopped(): Boolean
    fun play()
}

/**
 * Keeps a small ring of buffers queued on a source so long music is never fully decoded:
 * memory use is bounded by `bufferCount * chunkSamples`.
 *
 * With a [loopRegion] a looping stream plays from the start once, then repeats the region; when it is not
 * looping the region is ignored and the stream plays to its end.
 *
 * [reserveBuffers] more are queued, one per [update], so the sound goes on while no update comes (a scene load).
 */
class StreamingPlayer(
    private val decoder: PcmStreamDecoder,
    private val sink: StreamSink,
    var looping: Boolean = false,
    private val bufferCount: Int = 4,
    chunkSamples: Int = 32768,
    private val loopRegion: LoopFrames? = null,
) : AutoCloseable {
    private val chunk = ShortArray(chunkSamples - chunkSamples % decoder.channels)
    private var bufferIds = sink.createBuffers(bufferCount)
    private var endOfStream = false
    private var closed = false

    /** Frames read from the decoder since its last rewind. */
    private var position = 0L

    /** The file frame each queued buffer starts at, oldest first, in the source's queue order. */
    private val queuedStarts = ArrayDeque<Long>(bufferCount)

    var paused = false

    var reserveBuffers = 0

    val isFinished: Boolean get() = endOfStream && sink.queuedCount() == 0

    val sampleRate: Int get() = decoder.sampleRate

    /**
     * The file frame being heard, given the source's `AL_SAMPLE_OFFSET` ([queueOffset], counted from the first buffer
     * still queued): the music's stream position a replay records.
     */
    fun playedFrame(queueOffset: Int): Long = (queuedStarts.firstOrNull() ?: position) + queueOffset.coerceAtLeast(0)

    /** Starts playing [fromFrame] frames into the file (a replay resuming a voice mid-way); a looping stream wraps. */
    fun start(fromFrame: Long = 0L) {
        val pastLoop = looping && loopRegion != null && fromFrame >= loopRegion.end
        if (fromFrame > 0 && !pastLoop && decoder.seek(fromFrame)) position = fromFrame else skip(fromFrame)
        val first = if (pendingFirst) 1 else 0
        pendingFirst = false
        for (i in first until bufferIds.size) fill(bufferIds[i])
        sink.play()
    }

    /** Refills processed buffers, and restarts the source after an underrun. */
    fun update() {
        if (closed) return
        sink.unqueueProcessed().forEach {
            queuedStarts.removeFirstOrNull()
            fill(it)
        }
        growReserve()
        if (!paused && sink.queuedCount() > 0 && sink.isStopped()) sink.play()
    }

    private fun growReserve() {
        if (endOfStream || bufferIds.size >= bufferCount + reserveBuffers) return
        val added = sink.createBuffers(1)
        bufferIds += added
        fill(added[0])
    }

    private fun fill(bufferId: Int) {
        var start = position
        var n = if (endOfStream) 0 else readChunk()
        if (n == 0 && !endOfStream && looping) {
            seekLoopStart()
            start = position
            n = readChunk()
        }
        if (n == 0) {
            endOfStream = true
            return
        }
        sink.upload(bufferId, chunk, n, decoder.channels, decoder.sampleRate)
        sink.queue(bufferId)
        queuedStarts.addLast(start)
    }

    /** Reads and drops [frames] frames; past the end a looping stream goes on from its loop start, else it ends. */
    private fun skip(frames: Long) {
        val channels = decoder.channels
        var left = frames
        var wrapsWithoutProgress = 0
        while (left > 0 && wrapsWithoutProgress < 2) {
            val n = readChunk()
            if (n == 0) {
                if (!looping) {
                    endOfStream = true
                    return
                }
                seekLoopStart()
                wrapsWithoutProgress++
                continue
            }
            wrapsWithoutProgress = 0
            val read = (n / channels).toLong()
            if (read > left) {
                keepTail(n, ((read - left) * channels).toInt())
                return
            }
            left -= read
        }
    }

    /**
     * The skip read past its target: the last [keep] of the [n] samples just read are queued first, so playback
     * starts exactly at the wanted frame.
     */
    private fun keepTail(n: Int, keep: Int) {
        val tail = chunk.copyOfRange(n - keep, n)
        val bufferId = bufferIds[0]
        sink.upload(bufferId, tail, keep, decoder.channels, decoder.sampleRate)
        sink.queue(bufferId)
        queuedStarts.addLast(position - keep / decoder.channels)
        pendingFirst = true
    }

    private var pendingFirst = false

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
        queuedStarts.clear()
        sink.deleteBuffers(bufferIds)
        decoder.close()
    }
}

/**
 * Native scratch memory comes from [NativeMemory]; the sample buffer is kept between [read]s, grown when a larger
 * [read] asks for more.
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

    override fun seek(frame: Long): Boolean {
        if (frame >= STBVorbis.stb_vorbis_stream_length_in_samples(handle)) return false
        return STBVorbis.stb_vorbis_seek(handle, frame.toInt())
    }

    override fun close() {
        STBVorbis.stb_vorbis_close(handle)
        NativeMemory.free(samples)
        samples = null
    }
}
