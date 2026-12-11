package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiTimer
import com.pafoid.skate.engine.render.rhi.glcommon.GpuQueryApi
import com.pafoid.skate.engine.render.rhi.glcommon.GpuTimerRing

/**
 * EXT_disjoint_timer_query `GL_TIME_ELAPSED_EXT` queries. Results come through `glGetQueryObjectuiv` (the 64-bit query
 * is not in Android's Java binding), so a span reads modulo 2^32 ns (4.3 s): plenty for a frame's passes.
 */
internal class GlesTimerQueries(private val api: GlesApi) : GpuQueryApi {
    override fun create() = api.genQuery()
    override fun begin(query: Int) = api.beginQuery(Gles.TIME_ELAPSED_EXT, query)
    override fun end() = api.endQuery(Gles.TIME_ELAPSED_EXT)
    override fun isAvailable(query: Int) = api.getQueryObjectui(query, Gles.QUERY_RESULT_AVAILABLE) != 0
    override fun resultNs(query: Int) = api.getQueryObjectui(query, Gles.QUERY_RESULT).toLong() and 0xFFFF_FFFFL
    override fun delete(query: Int) = api.deleteQuery(query)
}

/** [RhiTimer] over a [GpuTimerRing], like the GL 3.3 timer; a context loss drops the pending queries. */
internal class GlesTimer(private val device: GlesDevice) : RhiTimer, GlesObject {
    private var ring = GpuTimerRing(GlesTimerQueries(device.api))
    private var sample = 0L
    private var closed = false

    override val latestNs: Long
        get() {
            ring.collect()
            return ring.latestNs
        }

    fun begin() = ring.begin(sample)

    fun end() = ring.end(sample++)

    override fun lose() {
        ring = GpuTimerRing(GlesTimerQueries(device.api))
    }

    override fun restore() {}

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (!device.isContextLost) ring.destroy()
    }
}
