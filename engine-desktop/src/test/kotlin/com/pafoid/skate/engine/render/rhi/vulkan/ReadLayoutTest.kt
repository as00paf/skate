package com.pafoid.skate.engine.render.rhi.vulkan

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ReadLayoutTest {
    private fun counting(size: Int): ByteBuffer = ByteBuffer.allocateDirect(size).also { b ->
        for (i in 0 until size) b.put(i, i.toByte())
    }

    private fun ByteBuffer.list() = List(capacity()) { get(it).toInt() }

    @Test
    fun Unpack_SameLayout_CopiesAtThePosition_AndLeavesIt() {
        val out = ByteBuffer.allocateDirect(18).position(2)
        ReadLayout(4, 4).unpack(counting(16), 2, 2, out)
        assertEquals(listOf(0, 0) + (0 until 16), out.list())
        assertEquals(2, out.position())
    }

    @Test
    fun Unpack_TopFirstBgra_FlipsRowsAndSwapsChannels() {
        val out = ByteBuffer.allocateDirect(16)
        ReadLayout(4, 4, topFirst = true, swapRedBlue = true).unpack(counting(16), 2, 2, out)
        assertEquals(listOf(10, 9, 8, 11, 14, 13, 12, 15, 2, 1, 0, 3, 6, 5, 4, 7), out.list())
    }

    @Test
    fun Unpack_WidenedFormat_DropsTheFourthChannel() {
        val out = ByteBuffer.allocateDirect(6)
        ReadLayout(4, 3).unpack(counting(8), 2, 1, out)
        assertEquals(listOf(0, 1, 2, 4, 5, 6), out.list())
        assertThrows<IllegalArgumentException> { ReadLayout(1, 4) }
    }

    @Test
    fun Unpack_HalfFloats_GivesNativeFloats_WhateverTheBufferOrder() {
        val raw = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        listOf(0x3C00, 0x3800, 0xC000, 0x3555).forEachIndexed { i, half -> raw.putShort(i * 2, half.toShort()) }
        val out = ByteBuffer.allocateDirect(16).order(ByteOrder.BIG_ENDIAN)
        ReadLayout(8, 16, halves = true).unpack(raw, 1, 1, out)
        out.order(ByteOrder.nativeOrder())
        assertEquals(listOf(1f, 0.5f, -2f, 0.33325195f), List(4) { out.getFloat(it * 4) })
    }

    @Test
    fun HalfToFloat_SubnormalsLimitsAndSpecials() {
        assertEquals(1f / (1 shl 24), ReadLayout.halfToFloat(0x0001))
        assertEquals(6.1035156e-5f, ReadLayout.halfToFloat(0x0400))
        assertEquals(65504f, ReadLayout.halfToFloat(0x7BFF))
        assertEquals(-0f, ReadLayout.halfToFloat(0x8000))
        assertEquals(Float.NEGATIVE_INFINITY, ReadLayout.halfToFloat(0xFC00.toShort().toInt()))
        assertTrue(ReadLayout.halfToFloat(0x7E00).isNaN())
    }
}
