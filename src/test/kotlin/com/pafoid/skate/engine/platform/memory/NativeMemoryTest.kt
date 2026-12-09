package com.pafoid.skate.engine.platform.memory

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.lwjgl.system.MemoryUtil
import java.net.URLClassLoader
import java.nio.ByteOrder

/** ECS-49: the NativeMemory facade (TLG-12 §6 slice 3). */
class NativeMemoryTest {
    @Test
    fun Desktop_UsesLwjglsAllocator() {
        assertInstanceOf(LwjglNativeAllocator::class.java, NativeMemory.allocator)
    }

    @Test
    fun NoRegisteredAllocator_FallsBackToDirectBuffers() {
        val empty = URLClassLoader(emptyArray(), ClassLoader.getPlatformClassLoader())
        assertSame(DirectBufferAllocator, NativeMemory.select(empty))
    }

    @Test
    fun TypedBuffers_AreDirectNativeOrderedAndSized() {
        val floats = NativeMemory.allocFloats(5)
        val ints = NativeMemory.allocInts(3)
        val shorts = NativeMemory.allocShorts(7)
        val bytes = NativeMemory.alloc(9)
        try {
            assertEquals(listOf(5, 3, 7, 9), listOf(floats.capacity(), ints.capacity(), shorts.capacity(), bytes.capacity()))
            assertTrue(floats.isDirect && ints.isDirect && shorts.isDirect && bytes.isDirect)
            val native = ByteOrder.nativeOrder()
            assertEquals(listOf(native, native, native, native), listOf(floats.order(), ints.order(), shorts.order(), bytes.order()))
            floats.put(0, 1.5f); ints.put(2, 42); shorts.put(6, 7)
            assertEquals(1.5f, floats.get(0)); assertEquals(42, ints.get(2)); assertEquals(7.toShort(), shorts.get(6))
        } finally {
            NativeMemory.free(floats); NativeMemory.free(ints); NativeMemory.free(shorts); NativeMemory.free(bytes)
        }
    }

    @Test
    fun Calloc_IsZeroed() {
        val buffer = NativeMemory.calloc(256)
        try {
            assertTrue((0 until 256).all { buffer.get(it) == 0.toByte() })
        } finally {
            NativeMemory.free(buffer)
        }
    }

    @Test
    fun BuffersFromCodeNotMigratedYet_CanBeFreedHere_AndTheOtherWayRound() {
        NativeMemory.free(MemoryUtil.memAlloc(64))
        NativeMemory.free(MemoryUtil.memAllocFloat(16))
        MemoryUtil.memFree(NativeMemory.alloc(64))
        MemoryUtil.memFree(NativeMemory.allocFloats(16))
    }

    @Test
    fun FreeNull_DoesNothing() {
        NativeMemory.free(null)
    }

    @Test
    fun BadSizes_AreRefusedBeforeAllocating() {
        assertThrows<IllegalArgumentException> { NativeMemory.alloc(-1) }
        assertThrows<IllegalArgumentException> { NativeMemory.allocFloats(-1) }
        assertThrows<ArithmeticException> { NativeMemory.allocInts(Int.MAX_VALUE) }
    }

    @Test
    fun DirectBufferAllocator_GivesZeroedNativeOrderedBuffers_AndFreeIsANoOp() {
        val buffer = DirectBufferAllocator.alloc(32)
        assertTrue(buffer.isDirect)
        assertEquals(ByteOrder.nativeOrder(), buffer.order())
        assertEquals(32, buffer.capacity())
        assertTrue((0 until 32).all { DirectBufferAllocator.calloc(32).get(it) == 0.toByte() })
        DirectBufferAllocator.free(buffer)
        buffer.put(0, 3)
        assertEquals(3.toByte(), buffer.get(0))
    }
}
