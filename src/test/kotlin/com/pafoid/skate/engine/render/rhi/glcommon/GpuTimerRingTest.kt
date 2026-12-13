package com.pafoid.skate.engine.render.rhi.glcommon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpuTimerRingTest {

    /** Fake GL: query results become available [latency] frames after they end. */
    private class FakeQueries(private val latency: Int) : GpuQueryApi {
        var next = 1
        var frame = 0
        val endedAt = HashMap<Int, Int>()
        val value = HashMap<Int, Long>()
        var active = 0
        var nextResult = 0L
        override fun create() = next++
        override fun begin(query: Int) { active = query }
        override fun end() { endedAt[active] = frame; value[active] = nextResult }
        override fun isAvailable(query: Int) = endedAt[query]?.let { frame - it >= latency } ?: false
        override fun resultNs(query: Int): Long {
            check(isAvailable(query)) { "read before available: would stall" }
            return value.getValue(query)
        }
        override fun delete(query: Int) {}
        var disjointNext = false
        override fun disjoint() = disjointNext.also { disjointNext = false }
    }

    @Test
    fun GpuTimerRing_ReportsResultsWhenAvailableWithoutBlocking() {
        val api = FakeQueries(latency = 2)
        val ring = GpuTimerRing(api)
        for (f in 0L until 6L) {
            api.frame = f.toInt()
            api.nextResult = 1000L * (f + 1)
            ring.begin(f); ring.end(f)
            ring.collect()
            val expected = if (f < 2) -1L else 1000L * (f - 1)
            assertEquals(expected, ring.latestNs, "frame $f")
        }
    }

    @Test
    fun GlTimer_EachSpanIsOneSample_ReadWhenItEnds() {
        val api = FakeQueries(latency = 0)
        val timer = GlTimer(GpuTimerRing(api))
        assertEquals(-1L, timer.latestNs)
        api.nextResult = 750_000L
        timer.begin(); timer.end()
        assertEquals(750_000L, timer.latestNs)
        api.nextResult = 900_000L
        timer.begin(); timer.end()
        assertEquals(900_000L, timer.latestNs)
        timer.close(); timer.close()
    }

    @Test
    fun GpuTimerRing_DropsResultsInFlightAtADisjointEvent() {
        val api = FakeQueries(latency = 1)
        val ring = GpuTimerRing(api)
        api.nextResult = 500L
        ring.begin(0); ring.end(0)
        api.frame = 1
        api.disjointNext = true
        ring.collect()
        assertEquals(-1L, ring.latestNs, "a result across a disjoint event is undefined")
        api.nextResult = 800L
        ring.begin(1); ring.end(1)
        api.frame = 2
        ring.collect()
        assertEquals(800L, ring.latestNs)
    }
}
