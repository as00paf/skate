package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.RhiTimer

/** Injectable so the ring is testable without a context. */
internal interface GpuQueryApi {
    fun create(): Int
    fun begin(query: Int)
    fun end()
    fun isAvailable(query: Int): Boolean
    fun resultNs(query: Int): Long
    fun delete(query: Int)
}

/**
 * A ring of [depth] queries, read a few frames later without stalling the pipeline. [latestNs] is -1 until the first
 * result.
 *
 * `GL_GPU_DISJOINT_EXT` is not honoured: Mali (Pixel 8 Pro) raises it nearly every frame, so dropping the results in
 * flight left a timer on one sample from the loading frames for a whole run (a ShadowPass shown at 26 ms GPU while it
 * cost about 3). A sample across a real disjoint event is one wrong frame in a mean; desktop GL has no such flag.
 */
internal class GpuTimerRing(private val api: GpuQueryApi, private val depth: Int = 3) {
    private val queries = IntArray(depth)
    private val pending = BooleanArray(depth)
    private val issuedFrame = LongArray(depth)
    private var lastReadFrame = -1L

    var latestNs: Long = -1
        private set

    fun begin(frame: Long) {
        val slot = (frame % depth).toInt()
        if (queries[slot] == 0) queries[slot] = api.create()
        // A pending slot's result is dropped rather than waited for
        pending[slot] = false
        issuedFrame[slot] = frame
        api.begin(queries[slot])
    }

    fun end(frame: Long) {
        api.end()
        pending[(frame % depth).toInt()] = true
    }

    /** Never blocks. */
    fun collect() {
        for (slot in 0 until depth) {
            if (!pending[slot] || !api.isAvailable(queries[slot])) continue
            pending[slot] = false
            if (issuedFrame[slot] > lastReadFrame) {
                lastReadFrame = issuedFrame[slot]
                latestNs = api.resultNs(queries[slot])
            }
        }
    }

    fun destroy() {
        for (i in queries.indices) if (queries[i] != 0) api.delete(queries[i])
        queries.fill(0)
        pending.fill(false)
    }
}

/**
 * Finished samples are read when [latestNs] is asked for, so a frame checks availability once after its commands:
 * checking right after each span flushes the driver early and shifts frame timings.
 */
internal class GlTimer(private val ring: GpuTimerRing) : RhiTimer {
    private var sample = 0L
    private var closed = false

    override val latestNs: Long
        get() {
            ring.collect()
            return ring.latestNs
        }

    fun begin() = ring.begin(sample)

    fun end() = ring.end(sample++)

    override fun close() {
        if (closed) return
        closed = true
        ring.destroy()
    }
}

internal object NoTimer : RhiTimer {
    override val latestNs: Long = -1
    override fun close() {}
}
