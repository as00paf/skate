package com.pafoid.skate.engine.assets.pack

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicLong

/** Implementations are thread-safe: streamed terrain chunks are read from the common pool while the main thread loads. */
interface PackSource : Closeable {
    /** Fails when the range lies outside the pack. */
    fun read(position: Long, length: Int): ByteArray

    override fun close() = Unit
}

class ByteArrayPackSource(private val bytes: ByteArray) : PackSource {
    override fun read(position: Long, length: Int): ByteArray {
        require(position >= 0 && length >= 0 && position + length <= bytes.size) { "range $position+$length lies outside the pack" }
        return bytes.copyOfRange(position.toInt(), position.toInt() + length)
    }
}

/** Positional reads share no file position, so no lock is needed. A pack inside a jar is the window at [baseOffset]. */
class FileChannelPackSource(val file: File, private val baseOffset: Long = 0, windowLength: Long = -1) : PackSource {
    private val channel: FileChannel = FileChannel.open(file.toPath(), StandardOpenOption.READ)

    /** For tests that check a pack is not read whole. */
    private val counter = AtomicLong()
    val bytesRead: Long get() = counter.get()

    private val windowLength: Long? = windowLength.takeIf { it >= 0 }

    init {
        val fits = baseOffset >= 0 && baseOffset + (this.windowLength ?: 0) <= channel.size()
        if (!fits) {
            channel.close()
            throw IOException("pack window $baseOffset+${this.windowLength} lies outside ${file.name}")
        }
    }

    val size: Long get() = windowLength ?: (channel.size() - baseOffset)

    override fun read(position: Long, length: Int): ByteArray {
        require(position >= 0 && length >= 0 && position + length <= size) { "range $position+$length lies outside ${file.name}" }
        val buffer = ByteBuffer.allocate(length)
        var at = baseOffset + position
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer, at)
            if (n < 0) throw IOException("unexpected end of ${file.name} at $at")
            at += n
        }
        counter.addAndGet(length.toLong())
        return buffer.array()
    }

    override fun close() = channel.close()
}
