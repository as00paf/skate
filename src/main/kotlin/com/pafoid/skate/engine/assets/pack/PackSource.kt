package com.pafoid.skate.engine.assets.pack

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/**
 * Random access to the bytes of an exported pack (AST-40). Implementations are thread-safe: streamed terrain chunks
 * read from the common pool while the main thread loads other assets.
 */
interface PackSource : Closeable {
    /** [length] bytes starting at [position]; fails when the range lies outside the pack. */
    fun read(position: Long, length: Int): ByteArray

    override fun close() = Unit
}

/** A pack already in memory (tests, the editor's export checks). */
class ByteArrayPackSource(private val bytes: ByteArray) : PackSource {
    override fun read(position: Long, length: Int): ByteArray {
        require(position >= 0 && length >= 0 && position + length <= bytes.size) { "range $position+$length lies outside the pack" }
        return bytes.copyOfRange(position.toInt(), position.toInt() + length)
    }
}

/**
 * A pack file read through a [FileChannel] with positional reads: only the requested ranges are read, and concurrent
 * readers do not share a file position, so no lock is needed.
 */
class FileChannelPackSource(val file: File) : PackSource {
    private val channel: FileChannel = FileChannel.open(file.toPath(), StandardOpenOption.READ)

    /** Bytes read so far through [read], for tests that check a pack is not read whole. */
    private val counter = java.util.concurrent.atomic.AtomicLong()
    val bytesRead: Long get() = counter.get()

    val size: Long get() = channel.size()

    override fun read(position: Long, length: Int): ByteArray {
        require(position >= 0 && length >= 0 && position + length <= channel.size()) { "range $position+$length lies outside ${file.name}" }
        val buffer = ByteBuffer.allocate(length)
        var at = position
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
