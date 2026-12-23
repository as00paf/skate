package com.pafoid.skate.engine.animation.replay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PoseRingTest {
    private fun ring(blocks: Int, frames: Int = FRAMES) = PoseRing(frames, blocks * BLOCK * 4L, BLOCK)

    private fun PoseRing.write(frame: Long, characters: Int) {
        begin(frame)
        for (c in 0 until characters) {
            val r = add(c, BONES)
            if (r >= 0) values(r).fill(frame * 100f + c, base(r), base(r) + BONES * POSE_BONE_STRIDE)
        }
    }

    private fun PoseRing.assertHolds(frame: Long, characters: Int) {
        assertTrue(isIntact(frame), "frame $frame")
        assertEquals(characters, countOf(frame))
        var c = 0
        forEachRecord(frame) { r ->
            assertEquals(c, entity(r))
            assertEquals(BONES, bones(r))
            val stored = values(r).slice(base(r) until base(r) + BONES * POSE_BONE_STRIDE).distinct()
            assertEquals(listOf(frame * 100f + c), stored, "frame $frame character $c")
            c++
        }
    }

    @Test
    fun ReservedStorage_HoldsEveryWantedFrame_WithoutGrowing() {
        val ring = ring(blocks = 1000)
        ring.reserve(3, 3 * BONES * POSE_BONE_STRIDE, BONES * POSE_BONE_STRIDE)
        val reserved = ring.memoryBytes

        for (f in 0L until 100L) ring.write(f, 3)

        assertEquals(reserved, ring.memoryBytes)
        assertEquals(100L - FRAMES, ring.validFrom)
        for (f in ring.validFrom until 100L) ring.assertHolds(f, 3)
    }

    @Test
    fun CharactersSpawnedLater_GrowTheStorage_AndNoWantedFrameIsLost() {
        val ring = ring(blocks = 1000)
        ring.reserve(1, BONES * POSE_BONE_STRIDE, BONES * POSE_BONE_STRIDE)

        for (f in 0L until 30L) ring.write(f, 1)
        for (f in 30L until 100L) {
            ring.write(f, 12)
            val oldest = maxOf(0L, f - FRAMES + 1)
            assertEquals(oldest, ring.validFrom, "after frame $f")
            for (kept in oldest..f) ring.assertHolds(kept, if (kept < 30L) 1 else 12)
        }

        val settled = ring.memoryBytes
        for (f in 100L until 200L) ring.write(f, 12)
        assertEquals(settled, ring.memoryBytes)
    }

    @Test
    fun AtTheLimit_TheOldestFramesAreDropped_AndTheKeptOnesAreWhole() {
        val ring = ring(blocks = 4)
        ring.reserve(2, 2 * BONES * POSE_BONE_STRIDE, BONES * POSE_BONE_STRIDE)

        for (f in 0L until 50L) ring.write(f, 2)

        assertTrue(ring.validFrom > 50L - FRAMES, "kept from ${ring.validFrom}")
        assertFalse(ring.isIntact(ring.validFrom - 1))
        for (f in ring.validFrom until 50L) ring.assertHolds(f, 2)
        assertTrue(ring.memoryBytes < 5 * BLOCK * 4L + 4096, "${ring.memoryBytes} B")
    }

    @Test
    fun AFrameLargerThanTheLimit_KeepsTheCharactersThatFit() {
        val ring = ring(blocks = 2)
        ring.write(0L, 100)
        assertTrue(ring.isIntact(0L))
        assertEquals(2 * (BLOCK / (BONES * POSE_BONE_STRIDE)), ring.countOf(0L))
        ring.write(1L, 1)
        assertFalse(ring.isIntact(0L))
        ring.assertHolds(1L, 1)
    }

    @Test
    fun Clear_ForgetsTheFramesAndKeepsTheStorage() {
        val ring = ring(blocks = 1000)
        for (f in 0L until 50L) ring.write(f, 5)
        val grown = ring.memoryBytes
        ring.clear()
        assertFalse(ring.isIntact(49L))
        for (f in 0L until 50L) ring.write(f, 5)
        assertEquals(grown, ring.memoryBytes)
        for (f in ring.validFrom until 50L) ring.assertHolds(f, 5)
    }

    private companion object {
        const val FRAMES = 20
        const val BONES = 3
        const val BLOCK = 100
    }
}
