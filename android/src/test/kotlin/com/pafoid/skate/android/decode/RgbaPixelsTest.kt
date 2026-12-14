package com.pafoid.skate.android.decode

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class RgbaPixelsTest {
    // 2x2: top row red, green; bottom row blue, white at half alpha
    private val rgba = byteArrayOf(
        -1, 0, 0, -1, 0, -1, 0, -1,
        0, 0, -1, -1, -1, -1, -1, 0x80.toByte(),
    )

    private fun ByteBuffer.bytes(): ByteArray = ByteArray(remaining()).also { get(it) }

    private fun bytes(channels: Int, flip: Boolean = false): ByteArray =
        RgbaPixels.convert(ByteBuffer.wrap(rgba), 2, 2, channels, flip).bytes()

    @Test
    fun flipRows_putsTheBottomRowFirst() {
        val pixels = ByteBuffer.allocateDirect(rgba.size).put(rgba).also { it.position(0) }
        RgbaPixels.flipRows(pixels, 8, 2)
        assertEquals(0, pixels.position())
        assertArrayEquals(rgba.copyOfRange(8, 16) + rgba.copyOfRange(0, 8), pixels.bytes())
    }

    @Test
    fun flipRows_leavesTheMiddleRowOfAnOddCount() {
        val three = ByteArray(12) { it.toByte() }
        val pixels = ByteBuffer.wrap(three.copyOf())
        RgbaPixels.flipRows(pixels, 4, 3)
        assertArrayEquals(three.copyOfRange(8, 12) + three.copyOfRange(4, 8) + three.copyOfRange(0, 4), pixels.bytes())
    }

    @Test
    fun threeChannels_dropsAlpha() =
        assertArrayEquals(byteArrayOf(-1, 0, 0, 0, -1, 0, 0, 0, -1, -1, -1, -1), bytes(3))

    @Test
    fun threeChannels_flipped() =
        assertArrayEquals(byteArrayOf(0, 0, -1, -1, -1, -1, -1, 0, 0, 0, -1, 0), bytes(3, flip = true))

    @Test
    fun oneChannel_isStbGrey() {
        // (77, 150, 29) * 255 / 256 for pure red, green, blue; white is 255
        assertArrayEquals(byteArrayOf(76, 149.toByte(), 28, -1), bytes(1))
    }

    @Test
    fun twoChannels_isGreyAndAlpha() =
        assertArrayEquals(byteArrayOf(76, -1, 149.toByte(), -1, 28, -1, -1, 0x80.toByte()), bytes(2))

    @Test
    fun convert_leavesTheSourceUnread() {
        val source = ByteBuffer.wrap(rgba)
        RgbaPixels.convert(source, 2, 2, 3, false)
        assertEquals(0, source.position())
    }
}
