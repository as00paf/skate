package com.pafoid.skate.engine.audio.replay

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Sample format of a [WavWriter] file. */
enum class WavFormat(val bytesPerSample: Int, val formatTag: Int) {
    /** 16-bit integer PCM: what every encoder and AVI player reads. */
    PCM16(2, 1),

    /** 32-bit IEEE float: the mix exactly as rendered, no clipping. */
    FLOAT32(4, 3),
}

/**
 * Writes interleaved float frames to a RIFF WAVE file as they come. The sizes in the header are written on [close],
 * so a file that was not closed (a crash mid-export) is not a valid WAV.
 */
class WavWriter(
    val file: File,
    val sampleRate: Int,
    val channels: Int = 2,
    val format: WavFormat = WavFormat.PCM16,
) : AutoCloseable {
    private val out = BufferedOutputStream(FileOutputStream(file), BUFFER_BYTES)
    private var scratch = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN)
    private var closed = false

    /** Frames written so far. */
    var frames = 0L
        private set

    init {
        out.write(header(0))
    }

    /** Appends [count] frames from [samples] (`count * channels` interleaved floats in [-1, 1]). */
    fun write(samples: FloatArray, count: Int) {
        check(!closed) { "WavWriter is closed" }
        val values = count * channels
        require(samples.size >= values) { "samples hold ${samples.size / channels} frames, $count asked" }
        val bytes = values * format.bytesPerSample
        if (scratch.capacity() < bytes) scratch = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        scratch.clear()
        for (i in 0 until values) {
            val s = samples[i]
            when (format) {
                WavFormat.PCM16 -> scratch.putShort(toPcm16(s))
                WavFormat.FLOAT32 -> scratch.putFloat(s)
            }
        }
        out.write(scratch.array(), 0, bytes)
        frames += count
    }

    /** The audio length in seconds. */
    val seconds: Double get() = frames.toDouble() / sampleRate

    override fun close() {
        if (closed) return
        closed = true
        out.close()
        RandomAccessFile(file, "rw").use { it.write(header(frames * channels * format.bytesPerSample)) }
    }

    private fun header(dataBytes: Long): ByteArray {
        val blockAlign = channels * format.bytesPerSample
        val b = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt((HEADER_BYTES - 8 + dataBytes).toInt())
        b.put("WAVE".toByteArray(Charsets.US_ASCII))
        b.put("fmt ".toByteArray(Charsets.US_ASCII)).putInt(FMT_BYTES)
        b.putShort(format.formatTag.toShort()).putShort(channels.toShort())
        b.putInt(sampleRate).putInt(sampleRate * blockAlign)
        b.putShort(blockAlign.toShort()).putShort((format.bytesPerSample * 8).toShort())
        b.put("data".toByteArray(Charsets.US_ASCII)).putInt(dataBytes.toInt())
        return b.array()
    }

    companion object {
        const val HEADER_BYTES = 44
        private const val FMT_BYTES = 16
        private const val BUFFER_BYTES = 1 shl 16

        fun toPcm16(s: Float): Short {
            val v = if (s.isNaN()) 0f else s.coerceIn(-1f, 1f)
            return (v * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
