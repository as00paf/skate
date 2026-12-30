package com.pafoid.skate.editor.ui.windows.debug

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class ProfilerModelTest {
    private var tick = 0
    private var cpuNanos = 0L
    private var now = 0L

    private val model = ProfilerModel(
        readFigures = {
            tick++
            ProfilerFigures(tick + 0.1f, tick + 0.2f, tick + 0.3f, tick, tick + 100L, tick + 200L, tick + 0.4f)
        },
        readThreads = { listOf(ThreadReading(1, "main", "STATE_$tick", cpuNanos)) },
    )

    private fun run(seconds: Int, cpuShare: Double) = repeat(seconds) {
        now += SECOND
        cpuNanos += (SECOND * cpuShare).toLong()
        model.sample(now)
    }

    private fun shown() = with(model.history) {
        listOf(
            model.figures, model.threads, currentIndex, currentSize,
            frameTimes.toList(), fpsValues.toList(), physicsStepTimes.toList(), memoryUsage.toList(),
        )
    }

    @Test
    fun ProfilerModel_KeepsEveryFigureWhileFrozen() {
        run(seconds = 3, cpuShare = 0.25)
        val before = shown()
        assertEquals(25f, model.threads.single().percent, 0.01f)

        model.freeze()
        run(seconds = 4, cpuShare = 0.75)
        assertEquals(before, shown())

        model.unfreeze()
        run(seconds = 2, cpuShare = 0.75)
        shown().zip(before).forEach { (after, old) -> assertNotEquals(old, after) }
    }

    @Test
    fun ProfilerModel_LeavesFrozenTimeOutOfCpuUsage() {
        run(seconds = 2, cpuShare = 0.25)
        model.freeze()
        run(seconds = 10, cpuShare = 1.0)
        model.unfreeze()

        run(seconds = 1, cpuShare = 1.0)
        assertEquals(25f, model.threads.single().percent, 0.01f)
        run(seconds = 1, cpuShare = 0.5)
        assertEquals(50f, model.threads.single().percent, 0.01f)
    }

    private companion object {
        const val SECOND = 1_000_000_000L
    }
}
