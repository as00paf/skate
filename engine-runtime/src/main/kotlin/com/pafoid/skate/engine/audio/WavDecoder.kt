package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.decode.DecodedAudio
import com.pafoid.skate.engine.audio.replay.WavWriter
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams a RIFF WAVE file as 16-bit PCM, reading only what [read] asks for: integer PCM of 8, 16, 24 or 32 bits and
 * 32-bit float, 1 or 2 channels, plain or `WAVE_FORMAT_EXTENSIBLE`. Any other file fails with an [IOException] that
 * names its format.
 */
class WavDecoder(private val file: File) : PcmStreamDecoder {
    private val input = RandomAccessFile(file, "r")
    private val layout = try {
        WavHeader(input, file.path).read()
    } catch (e: IOException) {
        input.close()
        throw e
    }
    private val bytesPerSample = layout.bits / Byte.SIZE_BITS
    private val samples = layout.dataBytes / (bytesPerSample * layout.channels) * layout.channels
    private var position = 0L
    private var bytes = ByteBuffer.allocate(0)

    override val channels: Int = layout.channels
    override val sampleRate: Int = layout.sampleRate

    /** The file's length in seconds, from its header. */
    val seconds: Double get() = samples.toDouble() / channels / sampleRate

    constructor(path: String) : this(File(path))

    init {
        rewind()
    }

    override fun read(out: ShortArray): Int {
        val count = minOf((out.size - out.size % channels).toLong(), samples - position).toInt()
        val wanted = count * bytesPerSample
        if (bytes.capacity() < wanted) bytes = ByteBuffer.allocate(wanted).order(ByteOrder.LITTLE_ENDIAN)
        input.readFully(bytes.array(), 0, wanted)
        for (i in 0 until count) out[i] = sampleAt(i * bytesPerSample)
        position += count
        return count
    }

    private fun sampleAt(at: Int): Short = when {
        layout.isFloat -> WavWriter.toPcm16(bytes.getFloat(at))
        bytesPerSample == 1 -> (((bytes.get(at).toInt() and 0xFF) - UNSIGNED_MIDPOINT) shl Byte.SIZE_BITS).toShort()
        else -> bytes.getShort(at + bytesPerSample - Short.SIZE_BYTES)
    }

    override fun rewind() {
        input.seek(layout.dataStart)
        position = 0
    }

    override fun close() = input.close()

    /** Decodes the whole file (for short, non-streamed sounds); 8-bit samples stay 8-bit. */
    fun readAll(): DecodedAudio {
        rewind()
        val bits = minOf(layout.bits, Short.SIZE_BITS)
        val size = samples * (bits / Byte.SIZE_BITS)
        if (size > Int.MAX_VALUE) throw IOException("'${file.path}' is too long to load whole")
        val pcm = ByteArray(size.toInt())
        if (bits == Byte.SIZE_BITS) input.readFully(pcm) else fill(pcm)
        return DecodedAudio(pcm, channels, bits, sampleRate)
    }

    private fun fill(pcm: ByteArray) {
        val out = ByteBuffer.wrap(pcm).order(ByteOrder.nativeOrder()).asShortBuffer()
        val chunk = ShortArray(CHUNK_SAMPLES)
        while (out.hasRemaining()) out.put(chunk, 0, read(chunk))
    }
}

private const val CHUNK_SAMPLES = 16_384
private const val UNSIGNED_MIDPOINT = 128

private class WavLayout(
    val isFloat: Boolean,
    val channels: Int,
    val sampleRate: Int,
    val bits: Int,
    val dataStart: Long,
    val dataBytes: Long,
)

private class WavFmt(val tag: Int, val channels: Int, val sampleRate: Int, val bits: Int)

private class WavHeader(private val input: RandomAccessFile, private val path: String) {
    private val length = input.length()

    fun read(): WavLayout {
        val riff = bytesAt(0, RIFF_BYTES)
        if (riff == null || tag(riff, 0) != "RIFF" || tag(riff, 8) != "WAVE") refuse("not a WAV file")
        var fmt: WavFmt? = null
        var at = RIFF_BYTES.toLong()
        while (true) {
            val chunk = bytesAt(at, CHUNK_HEADER_BYTES) ?: break
            val body = at + CHUNK_HEADER_BYTES
            val size = minOf(chunk.getInt(4).toLong() and 0xFFFFFFFFL, length - body)
            when (tag(chunk, 0)) {
                "fmt " -> fmt = readFmt(body, size)
                "data" -> return layout(fmt ?: refuse("no fmt chunk before the data"), body, size)
            }
            at = body + size + (size and 1)
        }
        refuse("no ${if (fmt == null) "fmt" else "data"} chunk")
    }

    private fun readFmt(body: Long, size: Long): WavFmt {
        val b = bytesAt(body, minOf(size, FMT_EXTENSIBLE_BYTES).toInt())
        if (b == null || size < FMT_BYTES) refuse("fmt chunk of $size bytes")
        val tag = b.getShort(0).toInt() and 0xFFFF
        val extended = tag == EXTENSIBLE && size >= FMT_EXTENSIBLE_BYTES
        return WavFmt(
            tag = if (extended) b.getShort(24).toInt() and 0xFFFF else tag,
            channels = b.getShort(2).toInt(),
            sampleRate = b.getInt(4),
            bits = b.getShort(14).toInt(),
        )
    }

    private fun layout(fmt: WavFmt, start: Long, size: Long): WavLayout {
        val supported = when (fmt.tag) {
            PCM -> fmt.bits in PCM_BITS
            IEEE_FLOAT -> fmt.bits == Float.SIZE_BITS
            else -> false
        }
        if (!supported) refuse("${fmt.bits}-bit ${formatName(fmt.tag)} WAV is not supported")
        if (fmt.channels !in 1..2) refuse("${fmt.channels} channels; only 1 or 2 are supported")
        if (fmt.sampleRate <= 0) refuse("sample rate ${fmt.sampleRate}")
        return WavLayout(fmt.tag == IEEE_FLOAT, fmt.channels, fmt.sampleRate, fmt.bits, start, size)
    }

    private fun refuse(reason: String): Nothing = throw IOException("'$path': $reason")

    private fun formatName(tag: Int) = when (tag) {
        PCM -> "PCM"
        IEEE_FLOAT -> "float"
        else -> "format $tag"
    }

    private fun bytesAt(at: Long, count: Int): ByteBuffer? {
        if (at + count > length) return null
        val bytes = ByteArray(count)
        input.seek(at)
        input.readFully(bytes)
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun tag(bytes: ByteBuffer, at: Int) = String(bytes.array(), at, 4, Charsets.ISO_8859_1)

    private companion object {
        const val RIFF_BYTES = 12
        const val CHUNK_HEADER_BYTES = 8
        const val FMT_BYTES = 16
        const val FMT_EXTENSIBLE_BYTES = 26L
        const val PCM = 1
        const val IEEE_FLOAT = 3
        const val EXTENSIBLE = 0xFFFE
        val PCM_BITS = setOf(8, 16, 24, 32)
    }
}
