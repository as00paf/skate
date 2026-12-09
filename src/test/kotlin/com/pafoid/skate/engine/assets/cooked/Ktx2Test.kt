package com.pafoid.skate.engine.assets.cooked

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Ktx2Test {
    private fun levels(w: Int, h: Int, count: Int) = List(count) { l ->
        ByteArray(Astc.blocks(maxOf(1, w shr l), maxOf(1, h shr l)) * Astc.BLOCK_BYTES) { (it + l).toByte() }
    }

    @Test
    fun RoundTrip_KeepsFormatSizeAndEveryLevel() {
        val image = Ktx2.Image(Ktx2.ASTC_4x4_SRGB, 20, 8, levels(20, 8, 5))
        val back = Ktx2.decode(Ktx2.encode(image))
        assertEquals(Ktx2.ASTC_4x4_SRGB, back.vkFormat)
        assertTrue(back.srgb)
        assertEquals(20 to 8, back.width to back.height)
        assertEquals(5, back.levels.size)
        image.levels.zip(back.levels).forEach { (a, b) -> assertArrayEquals(a, b) }
    }

    @Test
    fun Header_FollowsTheKtx2Layout() {
        val bytes = Ktx2.encode(Ktx2.Image(Ktx2.ASTC_4x4_UNORM, 16, 16, levels(16, 16, 3)))
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertTrue(Ktx2.isKtx2(bytes))
        assertEquals(Ktx2.ASTC_4x4_UNORM, b.getInt(12))
        assertEquals(1, b.getInt(16), "typeSize")
        assertEquals(1, b.getInt(36), "faces")
        assertEquals(3, b.getInt(40), "levels")
        assertEquals(80 + 3 * 24, b.getInt(48), "the descriptor follows the level index")
        assertEquals(44, b.getInt(52))
        assertEquals(162, bytes[b.getInt(48) + 12].toInt() and 0xFF, "KHR_DF_MODEL_ASTC")
        val offsets = (0 until 3).map { b.getLong(80 + it * 24) }
        offsets.forEach { assertEquals(0L, it % 16, "levels are block aligned") }
        assertTrue(offsets[2] < offsets[1] && offsets[1] < offsets[0], "smallest level first")
    }

    @Test
    fun Decode_RefusesOtherFiles() {
        assertThrows<IOException> { Ktx2.decode("PNG....".toByteArray()) }
        val bytes = Ktx2.encode(Ktx2.Image(Ktx2.ASTC_4x4_UNORM, 8, 8, levels(8, 8, 1)))
        assertThrows<IOException> { Ktx2.decode(bytes.copyOf(bytes.size - 4)) }
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(12, 37)
        assertThrows<IOException> { Ktx2.decode(bytes) }
    }
}
