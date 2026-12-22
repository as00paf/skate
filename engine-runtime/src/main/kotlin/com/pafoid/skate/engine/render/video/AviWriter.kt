package com.pafoid.skate.engine.render.video

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A RIFF AVI file with one MJPEG stream and, when [channels] is not 0, one 16-bit PCM stream. The sizes and counts in
 * the header are written by [close].
 */
@Suppress("TooManyFunctions")
internal class AviWriter(
    private val file: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val sampleRate: Int,
    private val channels: Int,
) {
    private val out = BufferedOutputStream(FileOutputStream(file), BUFFER_BYTES)
    private val blockAlign = channels * BYTES_PER_SAMPLE
    private var index = little(INITIAL_INDEX_BYTES)
    private var moviBytes = FOURCC_BYTES
    private var frames = 0
    private var audioBytes = 0
    private var largestFrame = 0
    private var largestAudio = 0

    init {
        out.write(header())
    }

    fun writeVideo(jpeg: ByteArray) {
        writeChunk(VIDEO_CHUNK, jpeg)
        frames++
        largestFrame = maxOf(largestFrame, jpeg.size)
    }

    fun writeAudio(pcm: ByteArray) {
        writeChunk(AUDIO_CHUNK, pcm)
        audioBytes += pcm.size
        largestAudio = maxOf(largestAudio, pcm.size)
    }

    private fun writeChunk(id: String, data: ByteArray) {
        val padded = data.size + data.size % 2
        val total = moviBytes.toLong() + CHUNK_HEADER_BYTES + padded + index.position() + HEADER_RESERVE
        if (total > MAX_FILE_BYTES) throw IOException("${file.name} is full: an AVI file holds at most 2 GB")
        addToIndex(id, data.size)
        val head = little(CHUNK_HEADER_BYTES)
        head.id(id).putInt(data.size)
        out.write(head.array())
        out.write(data)
        if (padded > data.size) out.write(0)
        moviBytes += CHUNK_HEADER_BYTES + padded
    }

    private fun addToIndex(id: String, bytes: Int) {
        if (index.remaining() < INDEX_ENTRY_BYTES) {
            index = little(index.capacity() * 2).put(index.array(), 0, index.position())
        }
        index.id(id).putInt(KEY_FRAME).putInt(moviBytes).putInt(bytes)
    }

    fun close() {
        out.use {
            val head = little(CHUNK_HEADER_BYTES)
            head.id("idx1").putInt(index.position())
            it.write(head.array())
            it.write(index.array(), 0, index.position())
        }
        RandomAccessFile(file, "rw").use { it.write(header()) }
    }

    /** Lets go of the file, which stays incomplete. */
    fun abandon() = out.close()

    private fun header(): ByteArray {
        val streams = if (channels > 0) listOf(videoStream(), audioStream()) else listOf(videoStream())
        val main = chunk("avih", mainHeader(streams.size))
        val headers = list("hdrl", main + streams.reduce(ByteArray::plus))
        val body = CHUNK_HEADER_BYTES + moviBytes + CHUNK_HEADER_BYTES + index.position()
        val riffBytes = FOURCC_BYTES + headers.size + body
        val b = little(RIFF_HEADER_BYTES + headers.size + RIFF_HEADER_BYTES)
        b.id("RIFF").putInt(riffBytes).id("AVI ")
        b.put(headers)
        b.id("LIST").putInt(moviBytes).id("movi")
        return b.array()
    }

    private fun mainHeader(streams: Int): ByteArray {
        val perSecond = largestFrame.toLong() * fps + sampleRate * blockAlign
        val b = little(MAIN_HEADER_BYTES)
        b.putInt(MICROS_PER_SECOND / fps).putInt(perSecond.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).putInt(0)
        b.putInt(HAS_INDEX or INTERLEAVED).putInt(frames).putInt(0).putInt(streams).putInt(largestFrame)
        b.putInt(width).putInt(height)
        return b.array()
    }

    private fun videoStream(): ByteArray {
        val format = little(BITMAP_HEADER_BYTES)
        format.putInt(BITMAP_HEADER_BYTES).putInt(width).putInt(height).putShort(1).putShort(BITS_PER_PIXEL)
        format.id("MJPG").putInt(width * height * BITS_PER_PIXEL / Byte.SIZE_BITS)
        val header = streamHeader("vids", "MJPG", scale = 1, rate = fps, length = frames, largestFrame, sampleSize = 0)
        return list("strl", chunk("strh", header) + chunk("strf", format.array()))
    }

    private fun audioStream(): ByteArray {
        val bytesPerSecond = sampleRate * blockAlign
        val format = little(WAVE_FORMAT_BYTES)
        format.putShort(PCM).putShort(channels.toShort()).putInt(sampleRate).putInt(bytesPerSecond)
        format.putShort(blockAlign.toShort()).putShort((BYTES_PER_SAMPLE * Byte.SIZE_BITS).toShort())
        val header = streamHeader(
            "auds", null, scale = blockAlign, rate = bytesPerSecond, length = audioBytes / blockAlign, largestAudio,
            sampleSize = blockAlign,
        )
        return list("strl", chunk("strh", header) + chunk("strf", format.array()))
    }

    @Suppress("LongParameterList")
    private fun streamHeader(
        type: String, handler: String?, scale: Int, rate: Int, length: Int, largest: Int, sampleSize: Int,
    ): ByteArray {
        val b = little(STREAM_HEADER_BYTES)
        b.id(type)
        if (handler != null) b.id(handler) else b.putInt(0)
        b.putInt(0).putInt(0).putInt(0).putInt(scale).putInt(rate).putInt(0).putInt(length).putInt(largest)
        b.putInt(DEFAULT_QUALITY).putInt(sampleSize)
        if (type == "vids") b.putShort(0).putShort(0).putShort(width.toShort()).putShort(height.toShort())
        return b.array()
    }

    private fun chunk(id: String, data: ByteArray): ByteArray =
        little(CHUNK_HEADER_BYTES + data.size).id(id).putInt(data.size).put(data).array()

    private fun list(id: String, data: ByteArray): ByteArray =
        little(RIFF_HEADER_BYTES + data.size).id("LIST").putInt(FOURCC_BYTES + data.size).id(id).put(data).array()

    private companion object {
        const val BUFFER_BYTES = 1 shl 16
        const val INITIAL_INDEX_BYTES = 1 shl 14
        const val INDEX_ENTRY_BYTES = 16
        const val FOURCC_BYTES = 4
        const val CHUNK_HEADER_BYTES = 8
        const val RIFF_HEADER_BYTES = 12
        const val MAIN_HEADER_BYTES = 56
        const val STREAM_HEADER_BYTES = 56
        const val BITMAP_HEADER_BYTES = 40
        const val WAVE_FORMAT_BYTES = 16
        const val HEADER_RESERVE = 1024
        const val MAX_FILE_BYTES = Int.MAX_VALUE.toLong()
        const val BYTES_PER_SAMPLE = 2
        const val BITS_PER_PIXEL: Short = 24
        const val PCM: Short = 1
        const val MICROS_PER_SECOND = 1_000_000
        const val HAS_INDEX = 0x10
        const val INTERLEAVED = 0x100
        const val KEY_FRAME = 0x10
        const val DEFAULT_QUALITY = -1
        const val VIDEO_CHUNK = "00dc"
        const val AUDIO_CHUNK = "01wb"

        fun little(bytes: Int): ByteBuffer = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)

        fun ByteBuffer.id(fourcc: String): ByteBuffer = put(fourcc.toByteArray(Charsets.US_ASCII))
    }
}
