package com.pafoid.skate.engine.render.video

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads the samples of a 16-bit PCM WAV file in order, as the little-endian bytes they are stored in. */
internal class WavReader(private val file: File) : AutoCloseable {
    private val input = DataInputStream(BufferedInputStream(FileInputStream(file)))
    var sampleRate = 0
        private set
    var channels = 0
        private set
    private var remaining = 0L

    init {
        try {
            readHeader()
        } catch (e: EOFException) {
            input.close()
            throw IOException("${file.name} is not a complete WAV file", e)
        } catch (e: IOException) {
            input.close()
            throw e
        }
    }

    private fun readHeader() {
        val riff = bytes(RIFF_BYTES)
        val isWave = String(riff, 0, 4, Charsets.US_ASCII) == "RIFF" && String(riff, 8, 4, Charsets.US_ASCII) == "WAVE"
        if (!isWave) throw IOException("${file.name} is not a WAV file")
        var id = nextChunk()
        while (id != "data") {
            if (id == "fmt ") readFormat() else skip(remaining + remaining % 2)
            id = nextChunk()
        }
        if (sampleRate <= 0 || channels <= 0) throw IOException("${file.name} has no format before its samples")
    }

    private fun nextChunk(): String {
        val head = bytes(CHUNK_HEADER_BYTES)
        remaining = head.little().getInt(4).toLong() and 0xFFFF_FFFFL
        return String(head, 0, 4, Charsets.US_ASCII)
    }

    private fun readFormat() {
        val format = bytes((remaining + remaining % 2).toInt()).little()
        val tag = format.getShort(0).toInt()
        val bits = format.getShort(BITS_AT).toInt()
        if (tag != PCM || bits != Short.SIZE_BITS) {
            throw IOException("${file.name} must hold 16-bit PCM, has format $tag with $bits bits")
        }
        channels = format.getShort(2).toInt()
        sampleRate = format.getInt(4)
    }

    /** The next [frames] sample frames, fewer at the end of the file. */
    fun read(frames: Int): ByteArray {
        val wanted = minOf(frames.toLong() * channels * Short.SIZE_BYTES, remaining).toInt()
        val data = bytes(wanted)
        remaining -= wanted
        return data
    }

    override fun close() = input.close()

    private fun bytes(count: Int): ByteArray = ByteArray(count).also(input::readFully)

    private fun skip(count: Long) {
        var left = count
        while (left > 0) left -= bytes(minOf(left, SKIP_BYTES).toInt()).size
    }

    private fun ByteArray.little(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

    private companion object {
        const val RIFF_BYTES = 12
        const val CHUNK_HEADER_BYTES = 8
        const val BITS_AT = 14
        const val PCM = 1
        const val SKIP_BYTES = 8192L
    }
}
