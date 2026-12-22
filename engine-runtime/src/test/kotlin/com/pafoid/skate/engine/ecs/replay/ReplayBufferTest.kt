package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.utils.assertAllocatesLessThanInFreshJvm
import com.pafoid.skate.engine.utils.printAllocatedBytesPerFrame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayBufferTest {

    private val small =
        ReplaySettings(seconds = 1f, recordRate = 10f, movingEntities = 4, entities = 8, keyframeInterval = 5)

    @Test
    fun ReplayBuffer_WrapKeepsTheNewestFramesAndPlaysTheOldest() {
        val mover = entity("Mover")
        val scene = sceneWith(mover, entity("Static", 5f))
        val buffer = ReplayBuffer(small)
        repeat(50) { f ->
            mover.transform.translation.x = f.toFloat()
            buffer.record(scene, f * 0.1)
        }

        assertEquals(small.frames, buffer.capacity)
        assertEquals(49L, buffer.lastFrame)
        assertTrue(buffer.frameCount in 10..buffer.capacity, "kept ${buffer.frameCount} frames")
        assertEquals(4.9, buffer.endTime, 1e-9)
        assertEquals(buffer.firstFrame * 0.1, buffer.startTime, 1e-9)

        val playback = ReplayPlayback(buffer)
        playback.enter(scene)
        playback.seek(playback.startTime)
        playback.apply(scene)
        assertEquals(buffer.firstFrame.toFloat(), mover.transform.translation.x, 1e-5f)
        playback.exit(scene)
        assertEquals(49f, mover.transform.translation.x)
    }

    @Test
    fun ReplayBuffer_FrameAtFindsTheFrameAtOrBeforeATime() {
        val scene = sceneWith(entity("A"))
        val buffer = ReplayBuffer(small)
        repeat(6) { buffer.record(scene, it * 0.1) }

        assertEquals(0L, buffer.frameAt(-1.0))
        assertEquals(2L, buffer.frameAt(0.25))
        assertEquals(3L, buffer.frameAt(0.35))
        assertEquals(5L, buffer.frameAt(9.0))
        assertEquals(-1L, ReplayBuffer(small).frameAt(0.0))
    }

    @Test
    fun ReplayBuffer_ClearForgetsFramesAndEntities() {
        val scene = sceneWith(entity("A"))
        val buffer = ReplayBuffer(small)
        repeat(3) { buffer.record(scene, it * 0.1) }
        buffer.clear()

        assertTrue(buffer.isEmpty)
        assertEquals(0, buffer.entities.count)
    }

    @Test
    fun ReplayBuffer_DefaultSettingsPreallocateUnder64MegabytesForSixtySeconds() {
        val settings = ReplaySettings()
        val buffer = ReplayBuffer(settings)

        assertTrue(settings.frames >= 60 * 30, "frames ${settings.frames}")
        assertTrue(buffer.memoryBytes < 64L * MB, "replay buffer ${buffer.memoryBytes / MB} MB")
    }

    @Test
    fun ReplayBuffer_RecordingDoesNotAllocatePerFrame() {
        assertAllocatesLessThanInFreshJvm(64, ReplayBufferAllocationProbe::class.java)
    }
}

object ReplayBufferAllocationProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val movers = List(100) { entity("M$it", it.toFloat()) }
        val scene = sceneWith(*movers.toTypedArray(), *Array(400) { entity("S$it", -it.toFloat()) })
        val buffer = ReplayBuffer(ReplaySettings(seconds = 10f))
        printAllocatedBytesPerFrame(
            warmUpFrames = 600,
            change = { f -> movers.forEach { it.transform.translation.y = f * 0.01f } },
            record = { f -> buffer.record(scene, f / 30.0) },
        )
    }
}

private const val MB = 1024L * 1024L
