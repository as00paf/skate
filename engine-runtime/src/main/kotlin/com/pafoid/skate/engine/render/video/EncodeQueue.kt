package com.pafoid.skate.engine.render.video

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Runs [encoder] on a thread of its own. [write] hands over a frame as the GPU gives it and waits only when
 * [FRAMES] of them are still being encoded. An encoder's exception is rethrown by the next call.
 */
internal class EncodeQueue(private val encoder: VideoEncoder, private val spec: VideoSpec) {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(r, "video-encoder").apply { isDaemon = true } }
    private val format = encoder.frameFormat
    private val free = ArrayDeque<ByteBuffer>()
    private val busy = ArrayDeque<Pair<Future<*>, ByteBuffer>>()
    private val opened = thread.submit { encoder.open(spec) }
    private var finishing: Future<*>? = null
    private val swap = Array(2) { IntArray(spec.width) }

    /** Whether [write] would return without waiting for the encoder. */
    val isReady: Boolean
        get() = opened.isDone && (free.isNotEmpty() || busy.size < FRAMES || busy.first().first.isDone)

    /** [fill] writes a frame in [VideoEncoder.frameFormat], but RGBA bottom row first and with any alpha. */
    fun write(fill: (ByteBuffer) -> Unit) {
        await(opened)
        val frame = free.removeFirstOrNull() ?: if (busy.size < FRAMES) newFrame() else awaitOldest()
        frame.clear()
        fill(frame)
        busy += thread.submit {
            if (format == VideoFrameFormat.RGBA) makeTopDown(frame)
            encoder.writeFrame(frame.duplicate())
        } to frame
    }

    /**
     * Completes the file once every frame is encoded. Returns whether it is complete, which is always so with [wait];
     * without it, call again until it is. When it throws, [cancel] still has to be called.
     */
    fun finish(wait: Boolean = true): Boolean {
        val encoded = wait || (opened.isDone && busy.all { (work, _) -> work.isDone })
        val complete = encoded && startFinishing().let { wait || it.isDone }
        if (complete) {
            finishing?.let(::await)
            thread.shutdown()
        }
        return complete
    }

    /** Throws when a frame failed, so a broken file is never completed. */
    private fun startFinishing(): Future<*> = finishing ?: run {
        await(opened)
        while (busy.isNotEmpty()) awaitOldest()
        thread.submit(encoder::finish).also { finishing = it }
    }

    /** Stops after the frame being encoded and deletes the file. */
    fun cancel() {
        busy.forEach { (work, _) -> work.cancel(false) }
        busy.clear()
        try {
            await(thread.submit(encoder::cancel))
        } finally {
            thread.shutdown()
        }
    }

    private fun newFrame(): ByteBuffer =
        ByteBuffer.allocateDirect(format.bytes(spec.width, spec.height)).order(ByteOrder.nativeOrder())

    private fun awaitOldest(): ByteBuffer {
        val (work, frame) = busy.removeFirst()
        await(work)
        return frame
    }

    private fun await(work: Future<*>) {
        try {
            work.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    /** Swaps the rows in place and makes every pixel opaque: blending leaves any alpha behind. */
    private fun makeTopDown(frame: ByteBuffer) {
        val pixels = frame.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer()
        val opaque = if (ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN) 0xFF shl 24 else 0xFF
        val (low, high) = swap
        for (y in 0 until (spec.height + 1) / 2) {
            val bottom = y * spec.width
            val top = (spec.height - 1 - y) * spec.width
            pixels.position(bottom)
            pixels.get(low)
            pixels.position(top)
            pixels.get(high)
            for (x in low.indices) {
                low[x] = low[x] or opaque
                high[x] = high[x] or opaque
            }
            pixels.position(bottom)
            pixels.put(high)
            pixels.position(top)
            pixels.put(low)
        }
    }

    private companion object {
        const val FRAMES = 3
    }
}
