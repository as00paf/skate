package com.pafoid.skate.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AbBlocksTest {
    private fun run(
        count: Int,
        problems: (Int) -> List<String> = { emptyList() },
        value: (Int, Boolean) -> Double,
    ): AbBlocks {
        val blocks = AbBlocks(count)
        repeat(count) { i ->
            val on = blocks.nextIsOn
            blocks.add(AbBlocks.Block(on, mapOf(METRIC to value(i, on)), problems(i)))
        }
        return blocks
    }

    @Test
    fun blocksRunOffOnOnOff() {
        val order = ArrayList<Boolean>()
        run(8) { _, on -> order += on; 0.0 }
        assertEquals(listOf(false, true, true, false, false, true, true, false), order)
    }

    @Test
    fun aSteadyDrift_cancelsOut() {
        val cost = checkNotNull(run(8) { i, on -> 10.0 + i * 0.5 + if (on) 2.0 else 0.0 }.cost(METRIC))
        assertEquals(2.0, cost.median, 1e-9)
        assertEquals(1.5, cost.min, 1e-9)
        assertEquals(2.5, cost.max, 1e-9)
        assertEquals(4, cost.pairs)
    }

    @Test
    fun aBlockWithAProblem_dropsItsPairOnly() {
        val blocks = run(8, problems = { if (it == 1) listOf("hot") else emptyList() }) { i, on ->
            if (i == 1) 99.0 else if (on) 3.0 else 1.0
        }
        assertEquals(3, blocks.validPairs)
        assertEquals(2.0, checkNotNull(blocks.cost(METRIC)).max, 1e-9)
    }

    @Test
    fun noValidPairOrNoSuchMetric_hasNoCost() {
        val hot = run(4, problems = { listOf("hot") }) { _, _ -> 1.0 }
        assertNull(hot.cost(METRIC))
        assertNull(run(4) { _, _ -> 1.0 }.cost("other"))
    }

    @Test
    fun anIncompleteCycleOrAnExtraBlock_isRefused() {
        assertThrows(IllegalArgumentException::class.java) { AbBlocks(6) }
        val full = run(4) { _, _ -> 1.0 }
        assertTrue(full.done)
        assertThrows(IllegalStateException::class.java) { full.add(AbBlocks.Block(false, emptyMap())) }
    }

    @Test
    fun medianOfAnEvenCount_isTheMiddleMean() {
        assertEquals(2.5, AbBlocks.median(listOf(4.0, 1.0, 3.0, 2.0)), 1e-9)
        assertEquals(2.0, AbBlocks.median(listOf(3.0, 1.0, 2.0)), 1e-9)
    }

    private companion object {
        const val METRIC = "gpu"
    }
}
