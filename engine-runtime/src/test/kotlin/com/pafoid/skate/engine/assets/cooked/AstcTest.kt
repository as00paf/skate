package com.pafoid.skate.engine.assets.cooked

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import kotlin.math.log10
import kotlin.random.Random

class AstcTest {
    private fun image(w: Int, h: Int, texel: (Int, Int) -> IntArray) = ByteArray(w * h * 4).also { out ->
        for (y in 0 until h) for (x in 0 until w) texel(x, y).forEachIndexed { c, v -> out[(y * w + x) * 4 + c] = v.toByte() }
    }

    private fun psnr(a: ByteArray, b: ByteArray): Double {
        val mse = a.indices.sumOf { val d = (a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF); (d * d).toDouble() } / a.size
        return if (mse == 0.0) Double.POSITIVE_INFINITY else 10 * log10(255.0 * 255.0 / mse)
    }

    @Test
    fun BlockHeaders_AreTheTwoPlainBitLayouts() {
        val opaque = Astc.encode(image(4, 4) { x, _ -> intArrayOf(x * 60, 10, 200, 255) }, 4, 4)
        assertEquals(Astc.BLOCK_BYTES, opaque.size)
        // Block mode 0x053 (4x4 grid of 3-bit weights), one partition, endpoint mode 8 (bits 13..16).
        assertEquals(listOf(0x53, 0x00, 1), listOf(opaque[0].toInt() and 0xFF, opaque[1].toInt() and 0xFF, opaque[2].toInt() and 1))
        val translucent = Astc.encode(image(4, 4) { x, _ -> intArrayOf(x * 60, 10, 200, 100) }, 4, 4)
        // Block mode 0x042 (2-bit weights), endpoint mode 12.
        assertEquals(listOf(0x42, 0x80, 1), listOf(translucent[0].toInt() and 0xFF, translucent[1].toInt() and 0xFF, translucent[2].toInt() and 1))
    }

    @Test
    fun TwoColourBlocks_AndFlatBlocks_DecodeExactly() {
        val a = intArrayOf(250, 20, 30, 255)
        val b = intArrayOf(10, 40, 200, 128)
        val src = image(8, 8) { x, y -> if (y < 4) a else if ((x + y) % 2 == 0) a else b }
        assertArrayEquals(src, Astc.decode(Astc.encode(src, 8, 8), 8, 8))
    }

    @Test
    fun Gradients_StayClose() {
        val opaque = image(64, 64) { x, y -> intArrayOf(x * 4, y * 4, (x + y) * 2, 255) }
        val back = Astc.decode(Astc.encode(opaque, 64, 64), 64, 64)
        assertTrue(psnr(opaque, back) > 35.0, "opaque PSNR ${psnr(opaque, back)}")
        val translucent = image(64, 64) { x, y -> intArrayOf(x * 4, y * 4, (x + y) * 2, 255 - x) }
        val back2 = Astc.decode(Astc.encode(translucent, 64, 64), 64, 64)
        assertTrue(psnr(translucent, back2) > 30.0, "translucent PSNR ${psnr(translucent, back2)}")
    }

    @Test
    fun Noise_IsStillRecognisable() {
        val r = Random(7)
        val src = image(32, 32) { _, _ -> IntArray(4) { r.nextInt(256) } }
        val back = Astc.decode(Astc.encode(src, 32, 32), 32, 32)
        assertTrue(psnr(src, back) > 10.0, "PSNR ${psnr(src, back)}")
    }

    @Test
    fun SizesThatAreNotBlockMultiples_KeepEveryTexel() {
        val src = image(5, 3) { x, _ -> intArrayOf(x * 50, x * 30, 0, 255) }
        val blocks = Astc.encode(src, 5, 3)
        assertEquals(2 * Astc.BLOCK_BYTES, blocks.size)
        val back = Astc.decode(blocks, 5, 3)
        assertEquals(src.size, back.size)
        assertTrue(psnr(src, back) > 35.0)
    }

    @Test
    fun Decode_AppliesBlueContraction_WhenTheSecondEndpointIsDarker() {
        val block = Astc.encode(image(4, 4) { _, _ -> intArrayOf(0, 0, 0, 255) }, 4, 4)
        // Endpoint values from bit 17 are R0 R1 G0 G1 B0 B1 A0 A1; zero weights decode endpoint 0, blue_contract(v1, v3, v5, v7).
        val values = intArrayOf(200, 100, 200, 100, 50, 0, 255, 255)
        values.forEachIndexed { i, v -> for (b in 0 until 8) setBit(block, 17 + i * 8 + b, (v shr b) and 1) }
        for (bit in 96 until 128) setBit(block, bit, 0)
        val texel = Astc.decode(block, 4, 4).copyOfRange(0, 4).map { it.toInt() and 0xFF }
        assertEquals(listOf(50, 50, 0, 255), texel)
    }

    @Test
    fun Decode_ReadsVoidExtentBlocks() {
        val block = ByteArray(16)
        for (b in 0 until 9) setBit(block, b, (0x1FC shr b) and 1)
        for (bit in 12 until 64) setBit(block, bit, 1)
        intArrayOf(0xFF00, 0x8000, 0x0000, 0xFFFF).forEachIndexed { c, v -> for (b in 0 until 16) setBit(block, 64 + c * 16 + b, (v shr b) and 1) }
        assertEquals(listOf(255, 128, 0, 255), Astc.decode(block, 4, 4).copyOfRange(60, 64).map { it.toInt() and 0xFF })
    }

    @Test
    fun Decode_RefusesOtherLayouts() {
        val block = Astc.encode(image(4, 4) { _, _ -> intArrayOf(1, 2, 3, 4) }, 4, 4)
        setBit(block, 11, 1)
        assertThrows<IOException> { Astc.decode(block, 4, 4) }
        assertThrows<IOException> { Astc.decode(ByteArray(8), 4, 4) }
    }

    private fun setBit(block: ByteArray, bit: Int, value: Int) {
        val mask = 1 shl (bit and 7)
        block[bit shr 3] = if (value != 0) (block[bit shr 3].toInt() or mask).toByte() else (block[bit shr 3].toInt() and mask.inv()).toByte()
    }
}
