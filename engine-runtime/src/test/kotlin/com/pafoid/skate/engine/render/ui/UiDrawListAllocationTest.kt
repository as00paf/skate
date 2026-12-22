package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.utils.allocatedBytes
import com.pafoid.skate.engine.utils.assertAllocatesLessThanInFreshJvm
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiDrawListAllocationTest {
    private val atlas = Texture(64, 64, 1, 4)
    private val panel = Texture(32, 32, 1, 4)
    private val insets = NineSliceInsets(8, 8, 8, 8)

    private fun record(list: UiDrawList) = UiDrawListAllocationProbe.record(list, atlas, panel, insets)
    @Test
    fun SameFrameAgain_ReusesBatchesAndScissors() {
        val list = UiDrawList()
        record(list)
        val batches = list.batches.toList()
        val scissors = batches.map { it.scissor }
        record(list)
        assertEquals(batches.size, list.batches.size)
        batches.indices.forEach { i ->
            assertSame(batches[i], list.batches[i], "batch $i was reallocated")
            assertSame(scissors[i], list.batches[i].scissor, "scissor of batch $i was reallocated")
        }
    }

    @Test
    fun SteadyFrames_AllocateNothing() {
        assertAllocatesLessThanInFreshJvm(16 * 1024, UiDrawListAllocationProbe::class.java)
    }

    @Test
    fun ChangedScissor_IsNotConfusedWithTheCachedOne() {
        val list = UiDrawList()
        list.pushScissor(0, 0, 100, 100)
        list.drawQuad(10f, 10f, 10f, 10f)
        list.popScissor()
        val first = list.batches.single().scissor
        list.clear()
        list.pushScissor(0, 0, 50, 100)
        list.drawQuad(10f, 10f, 10f, 10f)
        list.popScissor()
        assertEquals(UiRect(0, 0, 50, 100), list.batches.single().scissor)
        assertEquals(UiRect(0, 0, 100, 100), first, "an earlier frame's rect must not change")
    }
}

object UiDrawListAllocationProbe {
    /** A frame shaped like the showcase: panels, nested clipped list rows, glyphs from an atlas. */
    fun record(list: UiDrawList, atlas: Texture, panel: Texture, insets: NineSliceInsets) {
        list.clear()
        list.drawNineSlice(10f, 10f, 300f, 200f, panel, insets)
        list.pushScissor(20, 20, 280, 180)
        for (row in 0 until 8) {
            list.drawQuad(20f, 20f + row * 30f, 280f, 28f, 0.2f, 0.3f, 0.5f, 0.9f)
            list.pushScissor(30, 20 + row * 30, 200, 28)
            for (c in 0 until 6) list.drawSdfGlyph(atlas, 30f + c * 12f, 22f + row * 30f, 10f, 20f, 0f, 0f, 0.1f, 0.1f)
            list.popScissor()
        }
        list.popScissor()
        list.drawQuad(400f, 10f, 100f, 40f)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val atlas = Texture(64, 64, 1, 4)
        val panel = Texture(32, 32, 1, 4)
        val insets = NineSliceInsets(8, 8, 8, 8)
        val list = UiDrawList()
        repeat(2_000) { record(list, atlas, panel, insets) } // warm up (JIT, pools)
        println(allocatedBytes { repeat(1_000) { record(list, atlas, panel, insets) } })
    }
}
