package com.pafoid.skate.engine.platform.host

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** ECS-50: frame times from a host's clock. */
class FrameClockTest {
    @Test
    fun Tick_GivesTheSecondsSinceThePreviousTick() {
        var now = 10.0
        val clock = FrameClock { now }
        now = 10.016
        assertEquals(0.016f, clock.tick(), 1e-6f)
        now = 10.05
        assertEquals(0.034f, clock.tick(), 1e-6f)
        assertEquals(0f, clock.tick())
    }

    @Test
    fun LongUptimes_KeepMillisecondPrecision() {
        // A Float clock (the old Time.getTime) loses the millisecond after about 2 hours; the host clock is a Double.
        var now = 100_000.0
        val clock = FrameClock { now }
        now += 0.001
        assertEquals(0.001f, clock.tick(), 1e-6f)
    }
}
