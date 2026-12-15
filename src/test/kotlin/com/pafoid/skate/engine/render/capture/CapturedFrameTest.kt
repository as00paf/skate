package com.pafoid.skate.engine.render.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CapturedFrameTest {

    @Test
    fun FromBottomUp_PutsTheTopRowFirst() {
        // 2 x 3, one grey level per row, bottom row first as GL reads it
        val rows = ByteArray(2 * 3 * 4) { i -> (i / 8 * 10 + i % 4).toByte() }

        val frame = CapturedFrame.fromBottomUp(2, 3, rows)

        assertEquals(0x14151617, frame.pixel(0, 0))
        assertEquals(0x14151617, frame.pixel(1, 0))
        assertEquals(0x0A0B0C0D, frame.pixel(1, 1))
        assertEquals(0x00010203, frame.pixel(0, 2))
    }

    @Test
    fun Pixel_PacksRgbaWithoutSignExtension() {
        val frame = CapturedFrame(1, 1, byteArrayOf(0xFF.toByte(), 0x80.toByte(), 0x01, 0xFE.toByte()))

        assertEquals(0xFF8001FE.toInt(), frame.pixel(0, 0))
    }

    @Test
    fun CapturedFrame_RejectsAByteCountThatDoesNotMatchTheSize() {
        assertThrows<IllegalArgumentException> { CapturedFrame(2, 2, ByteArray(15)) }
        assertThrows<IllegalArgumentException> { CapturedFrame.fromBottomUp(2, 2, ByteArray(12)) }
        assertThrows<IllegalArgumentException> { CapturedFrame(0, 2, ByteArray(0)) }
    }
}
