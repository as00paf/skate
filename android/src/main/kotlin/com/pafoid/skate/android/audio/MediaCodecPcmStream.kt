package com.pafoid.skate.android.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.pafoid.skate.engine.audio.PcmStreamDecoder
import java.io.IOException
import java.nio.ByteOrder

/**
 * The first audio track of [path], decoded by the platform's codec (Ogg Vorbis, MP3) to 16-bit interleaved PCM, a
 * codec buffer at a time. The extractor's Ogg reader passes the last page's granule position on to the codec, which
 * trims the stream's end as stb_vorbis does on the desktop. [mono] averages the channels into one.
 */
internal class MediaCodecPcmStream(private val path: String, mono: Boolean) : PcmStreamDecoder {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    private val sourceChannels: Int
    override val sampleRate: Int
    override val channels: Int
    private val queue: PcmQueue
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var closed = false

    init {
        var created: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("'$path' has no audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            sourceChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            created = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            created.configure(format, null, null, 0)
            created.start()
            codec = created
        } catch (e: Exception) {
            created?.release()
            extractor.release()
            throw if (e is IOException) e else IOException("Cannot decode '$path': ${e.message}", e)
        }
        queue = PcmQueue(sourceChannels, mono && sourceChannels > 1)
        channels = queue.outChannels
    }

    override fun read(out: ShortArray): Int {
        check(!closed) { "'$path' is closed" }
        var written = 0
        var idle = 0
        while (out.size - written >= channels) {
            if (!queue.isEmpty) {
                written += queue.take(out, written)
                continue
            }
            if (outputDone) break
            if (pump()) idle = 0
            else if (++idle > MAX_IDLE_PUMPS) throw IOException("'$path': the codec stopped producing output")
        }
        return written
    }

    override fun rewind() {
        check(!closed) { "'$path' is closed" }
        extractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        codec.flush()
        queue.clear()
        inputDone = false
        outputDone = false
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            codec.stop()
        } finally {
            codec.release()
            extractor.release()
        }
    }

    /**
     * Fills every free input buffer without waiting, so the codec's pipeline stays full, then waits for one output
     * buffer; true if anything moved.
     */
    private fun pump(): Boolean {
        var progressed = false
        while (!inputDone) {
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) break
            val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
            if (size < 0) {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                inputDone = true
            } else {
                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                extractor.advance()
            }
            progressed = true
        }
        val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
        if (index >= 0) {
            val buffer = codec.getOutputBuffer(index)!!
            buffer.limit(info.offset + info.size).position(info.offset)
            queue.refill(buffer.order(ByteOrder.nativeOrder()).asShortBuffer())
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            progressed = true
        } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            val format = codec.outputFormat
            val outChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val outRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            if (outChannels != sourceChannels || outRate != sampleRate) {
                throw IOException("'$path': the codec outputs $outChannels channels at $outRate Hz, the track has $sourceChannels at $sampleRate")
            }
            progressed = true
        }
        return progressed
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE_PUMPS = 500 // 5 s of empty 10 ms waits
    }
}
