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

    /**
     * Counts disjoint events (EXT_disjoint_timer_query) seen so far: results in flight across one are undefined. The
     * GL flag is one per context and cleared on read, so every ring reads it through one shared [GpuDisjointWatch].
     */
    fun disjointEpoch(): Long = 0
}

/**
 * `GL_GPU_DISJOINT_EXT` is cleared by each read. Read per timer, the first timer's read hid the event from the rest,
 * which then kept results the driver had marked undefined. One watch per context turns the flag into an
 * epoch every timer compares against its own.
 */
internal class GpuDisjointWatch(private val readFlag: () -> Boolean) {
    var epoch: Long = 0
        private set

    fun poll(): Long {
        if (readFlag()) epoch++
        return epoch
    }
}

/**
 * A ring of [depth] queries, read a few frames later without stalling the pipeline. [latestNs] is -1 until the first
 * result.
 */
internal class GpuTimerRing(private val api: GpuQueryApi, private val depth: Int = 3) {
    private val queries = IntArray(depth)
    private val pending = BooleanArray(depth)
    private val issuedFrame = LongArray(depth)
    private var lastReadFrame = -1L
    private var seenEpoch = api.disjointEpoch()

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

    /**
     * Never blocks. The disjoint check comes after the reads (the extension's order): an event that lands while the
     * results are read still discards them.
     */
    fun collect() {
        var readFrame = lastReadFrame
        var readNs = latestNs
        for (slot in 0 until depth) {
            if (!pending[slot] || !api.isAvailable(queries[slot])) continue
            pending[slot] = false
            if (issuedFrame[slot] > readFrame) {
                readFrame = issuedFrame[slot]
                readNs = api.resultNs(queries[slot])
            }
        }
        val epoch = api.disjointEpoch()
        if (epoch != seenEpoch) {
            seenEpoch = epoch
            pending.fill(false)
            return
        }
        lastReadFrame = readFrame
        latestNs = readNs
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
