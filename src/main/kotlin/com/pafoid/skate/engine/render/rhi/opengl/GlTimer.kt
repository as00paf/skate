package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RhiTimer
import org.lwjgl.opengl.GL15.GL_QUERY_RESULT
import org.lwjgl.opengl.GL15.GL_QUERY_RESULT_AVAILABLE
import org.lwjgl.opengl.GL15.glBeginQuery
import org.lwjgl.opengl.GL15.glDeleteQueries
import org.lwjgl.opengl.GL15.glEndQuery
import org.lwjgl.opengl.GL15.glGenQueries
import org.lwjgl.opengl.GL15.glGetQueryObjecti
import org.lwjgl.opengl.GL33.GL_TIME_ELAPSED
import org.lwjgl.opengl.GL33.glGetQueryObjectui64

/** Injectable so the ring is testable without a context. */
internal interface GpuQueryApi {
    fun create(): Int
    fun begin(query: Int)
    fun end()
    fun isAvailable(query: Int): Boolean
    fun resultNs(query: Int): Long
    fun delete(query: Int)
}

internal object GlTimerQueries : GpuQueryApi {
    override fun create() = glGenQueries()
    override fun begin(query: Int) = glBeginQuery(GL_TIME_ELAPSED, query)
    override fun end() = glEndQuery(GL_TIME_ELAPSED)
    override fun isAvailable(query: Int) = glGetQueryObjecti(query, GL_QUERY_RESULT_AVAILABLE) != 0
    override fun resultNs(query: Int) = glGetQueryObjectui64(query, GL_QUERY_RESULT)
    override fun delete(query: Int) = glDeleteQueries(query)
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
