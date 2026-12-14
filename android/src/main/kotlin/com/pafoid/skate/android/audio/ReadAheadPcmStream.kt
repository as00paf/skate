package com.pafoid.skate.android.audio

import com.pafoid.skate.engine.audio.PcmStreamDecoder
import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Decodes [source] on its own thread, up to [capacitySamples] ahead, so [read] on the frame thread only copies PCM.
 * The platform codec answers each buffer through binder calls to the media service, which cost the emulator's frame
 * thread a third of its frame on the emulator. [read] blocks only while the decoder has not caught up (the first read, a
 * rewind). Only the decoder thread touches [source], and it closes [source] when [close] stops it, so a codec call
 * still running never races the release.
 */
internal class ReadAheadPcmStream(
    private val source: PcmStreamDecoder,
    capacitySamples: Int = source.sampleRate * source.channels * SECONDS_AHEAD,
    private val name: String = "pcm",
) : PcmStreamDecoder {
    override val channels: Int = source.channels
    override val sampleRate: Int = source.sampleRate

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val ring = ShortArray(capacitySamples.coerceAtLeast(BLOCK_SAMPLES * 2))
    private var head = 0
    private var size = 0
    private var endOfStream = false
    private var failure: IOException? = null
    private var rewindPending = false
    private var generation = 0
    private var closed = false
    private val thread = Thread(::decode, "skate-pcm-$name").apply {
        isDaemon = true
        start()
    }

    override fun read(out: ShortArray): Int = lock.withLock {
        check(!closed) { "'$name' is closed" }
        var written = 0
        while (written < out.size) {
            if (size > 0 && !rewindPending) {
                val n = minOf(out.size - written, size, ring.size - head)
                System.arraycopy(ring, head, out, written, n)
                head = (head + n) % ring.size
                size -= n
                written += n
                changed.signalAll()
                continue
            }
            failure?.let { throw IOException(it.message, it) }
            if (closed || endOfStream && !rewindPending) break
            changed.await()
        }
        written
    }

    override fun rewind() = lock.withLock {
        check(!closed) { "'$name' is closed" }
        rewindPending = true
        generation++
        head = 0
        size = 0
        endOfStream = false
        failure = null
        changed.signalAll()
    }

    override fun close() {
        lock.withLock {
            if (closed) return
            closed = true
            changed.signalAll()
        }
        thread.join(CLOSE_TIMEOUT_MS)
    }

    private fun decode() {
        try {
            decodeUntilClosed()
        } finally {
            source.close()
        }
    }

    private fun decodeUntilClosed() {
        val block = ShortArray(BLOCK_SAMPLES - BLOCK_SAMPLES % channels.coerceAtLeast(1))
        while (true) {
            val readGeneration = lock.withLock {
                while (!closed && !rewindPending && (endOfStream || failure != null || ring.size - size < block.size)) {
                    changed.await()
                }
                if (closed) return
                generation
            }
            val n = try {
                if (lock.withLock { rewindPending }) {
                    source.rewind()
                    lock.withLock { if (generation == readGeneration) rewindPending = false }
                    continue
                }
                source.read(block)
            } catch (e: Exception) {
                lock.withLock {
                    if (generation == readGeneration) {
                        failure = e as? IOException ?: IOException("'$name': ${e.message}", e)
                        // A failed rewind waits for the next one, not a retry loop
                        rewindPending = false
                    }
                    changed.signalAll()
                }
                continue
            }
            lock.withLock {
                // A rewind while reading: the block is from before it
                if (generation != readGeneration) return@withLock
                if (n == 0) endOfStream = true else put(block, n)
                changed.signalAll()
            }
        }
    }

    /** The caller holds the lock and checked the room. */
    private fun put(block: ShortArray, n: Int) {
        var tail = (head + size) % ring.size
        var copied = 0
        while (copied < n) {
            val chunk = minOf(n - copied, ring.size - tail)
            System.arraycopy(block, copied, ring, tail, chunk)
            tail = (tail + chunk) % ring.size
            copied += chunk
        }
        size += n
    }

    private companion object {
        const val SECONDS_AHEAD = 2
        const val BLOCK_SAMPLES = 8192
        const val CLOSE_TIMEOUT_MS = 2_000L
    }
}
