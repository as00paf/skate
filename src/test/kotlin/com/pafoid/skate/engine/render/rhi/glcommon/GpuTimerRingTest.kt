package com.pafoid.skate.engine.render.rhi.glcommon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpuTimerRingTest {

    /** Query results become available [latency] frames after they end. */
    private class FakeQueries(
        private val latency: Int,
        val watch: GpuDisjointWatch = GpuDisjointWatch(DisjointFlag()),
    ) : GpuQueryApi {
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
        override fun disjointEpoch() = watch.poll()
    }

    /** The GL flag: one per context, cleared by each read. */
    private class DisjointFlag : () -> Boolean {
        var set = false
        override fun invoke() = set.also { set = false }
    }

    private val FakeQueries.flag get() = flagOf.getValue(watch)
    private val flagOf = HashMap<GpuDisjointWatch, DisjointFlag>()

    private fun queries(latency: Int, shared: Pair<GpuDisjointWatch, DisjointFlag>? = null): FakeQueries {
        val (watch, flag) = shared ?: DisjointFlag().let { GpuDisjointWatch(it) to it }
        flagOf[watch] = flag
        return FakeQueries(latency, watch)
    }

    @Test
    fun GpuTimerRing_ReportsResultsWhenAvailableWithoutBlocking() {
        val api = queries(latency = 2)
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
        val api = queries(latency = 0)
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
        val api = queries(latency = 1)
        val ring = GpuTimerRing(api)
        api.nextResult = 500L
        ring.begin(0); ring.end(0)
        api.frame = 1
        api.flag.set = true
        ring.collect()
        assertEquals(-1L, ring.latestNs, "a result across a disjoint event is undefined")
        api.nextResult = 800L
        ring.begin(1); ring.end(1)
        api.frame = 2
        ring.collect()
        assertEquals(800L, ring.latestNs)
    }

    @Test
    fun GpuTimerRing_EveryRingOnTheContextSeesOneDisjointEvent() {
        val flag = DisjointFlag()
        val shared = GpuDisjointWatch(flag) to flag
        val a = queries(latency = 1, shared)
        val b = queries(latency = 1, shared)
        val first = GpuTimerRing(a)
        val second = GpuTimerRing(b)
        a.nextResult = 500L
        first.begin(0); first.end(0)
        b.nextResult = 26_000L
        second.begin(0); second.end(0)
        a.frame = 1; b.frame = 1
        flag.set = true
        first.collect()
        second.collect()
        assertEquals(-1L, first.latestNs)
        assertEquals(-1L, second.latestNs, "the first ring's read cleared the GL flag; the second must still drop")
    }

    @Test
    fun GpuTimerRing_ADisjointEventDuringTheReadsDiscardsThem() {
        val flag = DisjointFlag()
        val api = object : GpuQueryApi by queries(latency = 0, GpuDisjointWatch(flag) to flag) {
            override fun resultNs(query: Int): Long = 700L.also { flag.set = true }
        }
        val ring = GpuTimerRing(api)
        ring.begin(0); ring.end(0)
        ring.collect()
        assertEquals(-1L, ring.latestNs, "the flag is checked after the reads")
    }
}
