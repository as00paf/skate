package com.pafoid.skate.engine.assets.cooked

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import kotlin.math.log10
import kotlin.random.Random

/** AST-76: the ETC2 RGB8 / RGBA8 (EAC) codec. The hand-built blocks pin the decoder to the spec's bit layout. */
class Etc2Test {
    private fun image(w: Int, h: Int, texel: (Int, Int) -> IntArray) = ByteArray(w * h * 4).also { out ->
        for (y in 0 until h) for (x in 0 until w) texel(x, y).forEachIndexed { c, v -> out[(y * w + x) * 4 + c] = v.toByte() }
    }

    private fun psnr(a: ByteArray, b: ByteArray): Double {
        val mse = a.indices.sumOf { val d = (a[it].toInt() and 0xFF) - (b[it].toInt() and 0xFF); (d * d).toDouble() } / a.size
        return if (mse == 0.0) Double.POSITIVE_INFINITY else 10 * log10(255.0 * 255.0 / mse)
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** The texel at ([x], [y]) of a decoded 4x4 block. */
    private fun at(rgba: ByteArray, x: Int, y: Int) = (0 until 4).map { rgba[(y * 4 + x) * 4 + it].toInt() and 0xFF }

    @Test
    fun BlockSizes_AreEightBytesForRgb_SixteenWithAlpha() {
        val src = image(8, 4) { x, _ -> intArrayOf(x * 30, 0, 0, 255) }
        assertEquals(2 * Etc2.RGB_BLOCK_BYTES, Etc2.encode(src, 8, 4, alpha = false).size)
        assertEquals(2 * Etc2.RGBA_BLOCK_BYTES, Etc2.encode(src, 8, 4, alpha = true).size)
        assertFalse(Etc2.hasAlpha(src, 8, 4))
        assertTrue(Etc2.hasAlpha(image(1, 1) { _, _ -> intArrayOf(0, 0, 0, 254) }, 1, 1))
    }

    @Test
    fun Decode_ReadsAnIndividualModeBlock() {
        // R1 15 R2 0 | G1 0 G2 15 | B 0 0 | tables 0 0, individual, flip 0 (left/right halves); texel (0,1) index 3.
        val block = bytes(0xF0, 0x0F, 0x00, 0x00, 0x00, 0x02, 0x00, 0x02)
        val rgba = Etc2.decode(block, 4, 4, alpha = false)
        assertEquals(listOf(255, 2, 2, 255), at(rgba, 0, 0), "left half, +2")
        assertEquals(listOf(247, 0, 0, 255), at(rgba, 0, 1), "index 3 is -8, clamped")
        assertEquals(listOf(2, 255, 2, 255), at(rgba, 3, 3), "right half")
    }

    @Test
    fun Decode_ReadsADifferentialModeBlock() {
        // R1 31 dR -4 | G1 0 dG +3 | B1 16 dB 0 | tables 7 1, differential, flip 1 (top/bottom halves).
        val block = bytes(0xFC, 0x03, 0x80, 0xE7, 0, 0, 0, 0)
        val rgba = Etc2.decode(block, 4, 4, alpha = false)
        assertEquals(listOf(255, 47, 179, 255), at(rgba, 3, 1), "top half: (255, 0, 132) + 47")
        assertEquals(listOf(227, 29, 137, 255), at(rgba, 0, 2), "bottom half: (222, 24, 132) + 5")
    }

    @Test
    fun Decode_ReadsAPlanarModeBlock() {
        // O = (63, 0, 0), H = (0, 127, 0), V = (0, 0, 63); blue's differential overflows (B1 0, dB -4): planar.
        val block = bytes(0x7E, 0x00, 0x04, 0x02, 0xFE, 0x00, 0x00, 0x3F)
        val rgba = Etc2.decode(block, 4, 4, alpha = false)
        assertEquals(listOf(255, 0, 0, 255), at(rgba, 0, 0))
        assertEquals(listOf(191, 64, 0, 255), at(rgba, 1, 0))
        assertEquals(listOf(64, 191, 0, 255), at(rgba, 3, 0))
        assertEquals(listOf(64, 0, 191, 255), at(rgba, 0, 3))
    }

    @Test
    fun Decode_ReadsAnEacAlphaBlock() {
        // Base 128, multiplier 2, table 0; texel a index 7 (+14), texel b index 3 (-15), the rest index 0 (-3).
        val alpha = bytes(0x80, 0x20, 0xEC, 0, 0, 0, 0, 0)
        val color = bytes(0, 0, 0, 0, 0, 0, 0, 0)
        val rgba = Etc2.decode(alpha + color, 4, 4, alpha = true)
        assertEquals(156, at(rgba, 0, 0)[3])
        assertEquals(98, at(rgba, 0, 1)[3], "texels run down the columns")
        assertEquals(122, at(rgba, 1, 0)[3])
    }

    @Test
    fun Decode_RefusesTAndHModeBlocks() {
        // Differential with R1 0 and dR -4: red overflows, which is T mode.
        assertThrows<IOException> { Etc2.decode(bytes(0x04, 0, 0, 0x02, 0, 0, 0, 0), 4, 4, alpha = false) }
        // Green overflows: H mode.
        assertThrows<IOException> { Etc2.decode(bytes(0x00, 0x04, 0, 0x02, 0, 0, 0, 0), 4, 4, alpha = false) }
        assertThrows<IOException> { Etc2.decode(ByteArray(4), 4, 4, alpha = false) }
    }

    @Test
    fun FlatBlocks_AndConstantAlpha_DecodeExactly() {
        val src = image(8, 8) { x, y ->
            val c = if (x < 4) intArrayOf(255, 0, 255) else if (y < 4) intArrayOf(0, 255, 0) else intArrayOf(255, 255, 255)
            intArrayOf(c[0], c[1], c[2], if (y < 4) 77 else 255)
        }
        assertArrayEquals(src, Etc2.decode(Etc2.encode(src, 8, 8, alpha = true), 8, 8, alpha = true))
    }

    @Test
    fun Gradients_StayClose() {
        val opaque = image(64, 64) { x, y -> intArrayOf(x * 4, y * 4, (x + y) * 2, 255) }
        val back = Etc2.decode(Etc2.encode(opaque, 64, 64, alpha = false), 64, 64, alpha = false)
        assertTrue(psnr(opaque, back) > 35.0, "opaque PSNR ${psnr(opaque, back)}")
        val translucent = image(64, 64) { x, y -> intArrayOf(x * 4, y * 4, (x + y) * 2, 255 - x * 3) }
        val back2 = Etc2.decode(Etc2.encode(translucent, 64, 64, alpha = true), 64, 64, alpha = true)
        assertTrue(psnr(translucent, back2) > 33.0, "translucent PSNR ${psnr(translucent, back2)}")
    }

    @Test
    fun Edges_UseTheSubblockModes() {
        // A hard vertical edge: planar mode blurs it, the left/right subblocks keep it.
        val src = image(4, 4) { x, _ -> if (x < 2) intArrayOf(200, 40, 40, 255) else intArrayOf(40, 40, 200, 255) }
        val back = Etc2.decode(Etc2.encode(src, 4, 4, alpha = false), 4, 4, alpha = false)
        assertTrue(psnr(src, back) > 30.0, "PSNR ${psnr(src, back)}")
    }

    @Test
    fun Noise_IsStillRecognisable() {
        val r = Random(7)
        val src = image(32, 32) { _, _ -> IntArray(4) { r.nextInt(256) } }
        val back = Etc2.decode(Etc2.encode(src, 32, 32, alpha = true), 32, 32, alpha = true)
        assertTrue(psnr(src, back) > 10.0, "PSNR ${psnr(src, back)}")
    }

    @Test
    fun SizesThatAreNotBlockMultiples_KeepEveryTexel() {
        val src = image(5, 3) { x, _ -> intArrayOf(x * 50, x * 30, 0, 255) }
        val blocks = Etc2.encode(src, 5, 3, alpha = false)
        assertEquals(2 * Etc2.RGB_BLOCK_BYTES, blocks.size)
        val back = Etc2.decode(blocks, 5, 3, alpha = false)
        assertEquals(src.size, back.size)
        assertTrue(psnr(src, back) > 30.0, "PSNR ${psnr(src, back)}")
    }
}
