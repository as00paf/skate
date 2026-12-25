package com.pafoid.skate.engine.render.clouds

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CloudHistoryTest {
    private fun frame(change: CloudFrame.() -> Unit = {}) = CloudFrame().apply {
        altitude = 1500f
        thickness = 1500f
        shapeScale = 6f
        change()
    }

    @Test
    fun Continues_WhileTheViewMoves_NotAcrossACut() {
        val before = frame()
        assertTrue(frame { cameraPosition.set(10f, 0f, 0f) }.continues(before))
        assertTrue(frame { forward.rotateY(0.3f) }.continues(before))
        assertTrue(frame { time = 0.1f }.continues(before))
        assertFalse(frame { cameraPosition.set(0f, 0f, 80f) }.continues(before))
        assertFalse(frame { forward.rotateY(1.2f) }.continues(before))
        assertFalse(frame { time = -30f }.continues(before), "a replay that jumped back")
        assertTrue(frame { altitude += 2f }.continues(before), "a layer that sinks during a weather transition")
        assertFalse(frame { altitude += 100f }.continues(before))
        assertFalse(frame { seed = 3 }.continues(before))
    }

    @Test
    fun Jitter_DrawsEveryTexelOfABlockInTurn_FromRayStartsSpreadOverTheStep() {
        val marches = 0 until CloudJitter.PHASES * 8
        val texels = marches.groupBy { CloudJitter.x(it) to CloudJitter.y(it) }
        assertEquals(setOf(0 to 0, 0 to 1, 1 to 0, 1 to 1), texels.keys)
        for ((texel, drawn) in texels) {
            assertEquals(8, drawn.size)
            assertEquals(CloudJitter.PHASES, drawn[1] - drawn[0])
            val starts = drawn.map(CloudJitter::start).sorted()
            val gaps = starts.zipWithNext { a, b -> b - a } + (starts.first() + 1f - starts.last())
            assertTrue(gaps.max() < 0.25f, "$texel starts at $starts")
        }
    }
}
