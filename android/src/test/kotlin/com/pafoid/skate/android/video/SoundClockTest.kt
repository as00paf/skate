package com.pafoid.skate.android.video

import org.junit.Assert.assertEquals
import org.junit.Test

class SoundClockTest {
    @Test
    fun thePacketsBeforeTheSound_areDropped_andTheRestStartsAtZero() {
        val clock = SoundClock(delaySamples = 2048, sampleRate = 48_000)
        assertEquals(listOf(null, null, 1L, 21_334L), listOf(0L, 21_333L, 42_667L, 64_000L).map(clock::videoTimeUs))
    }

    @Test
    fun aDelayBetweenPackets_keepsTheNearestOne() {
        val clock = SoundClock(delaySamples = 2112, sampleRate = 48_000)
        assertEquals(listOf(null, null, 0L, 20_000L), listOf(0L, 21_333L, 42_667L, 64_000L).map(clock::videoTimeUs))
    }

    @Test
    fun anEncoderThatAlreadySubtractsItsDelay_isNotShiftedAgain() {
        val clock = SoundClock(delaySamples = 2048, sampleRate = 48_000)
        assertEquals(listOf(null, null, 0L, 21_333L), listOf(-42_667L, -21_333L, 0L, 21_333L).map(clock::videoTimeUs))
    }
}
