package com.pafoid.skate.engine.launcher

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ServerLoopTest {
    private var clock = 0L
    private val sleeps = mutableListOf<Long>()

    private fun loop(ticks: Int, tickRate: Int = 60, work: (Int) -> Unit = {}): Pair<ServerLoop, MutableList<Float>> {
        val steps = mutableListOf<Float>()
        val loop = ServerLoop(
            tickRate,
            nowNanos = { clock },
            sleepNanos = { sleeps += it; clock += it },
            update = { dt ->
                steps += dt
                work(steps.size)
            },
            shouldStop = { steps.size >= ticks },
        )
        return loop to steps
    }

    @Test
    fun ServerLoop_RunsFixedStepsAtTheTickRate() {
        val (loop, steps) = loop(ticks = 120)
        assertEquals(120L, loop.run())
        assertTrue(steps.all { it == 1f / 60 })
        assertEquals(2.0, clock / 1e9, 0.001)
    }

    @Test
    fun ServerLoop_DropsTimeAfterALongTickInsteadOfCatchingUp() {
        val (loop, _) = loop(ticks = 4) { tick -> if (tick == 1) clock += 1_000_000_000L }
        loop.run()
        // after the one-second stall the loop resumes at the normal pace: three more full sleeps of about one step
        assertEquals(3, sleeps.size)
        assertTrue(sleeps.all { it in 16_000_000L..17_000_000L })
    }

    @Test
    fun ServerLoop_StopsBeforeTheFirstTickWhenAlreadyStopped() {
        val loop = ServerLoop(60, update = { error("no tick") }, shouldStop = { true })
        assertEquals(0L, loop.run())
    }
}
