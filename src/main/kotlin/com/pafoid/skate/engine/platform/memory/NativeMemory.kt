package com.pafoid.skate.engine.platform.memory

import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer
import java.util.ServiceLoader

/**
 * Allocates the off-heap buffers [NativeMemory] hands out. Buffers are direct and in the platform's byte order; only
 * the allocator that made a buffer may [free] it.
 */
interface NativeAllocator {
    /** [bytes] bytes, contents undefined. */
    fun alloc(bytes: Int): ByteBuffer

    /** [bytes] zeroed bytes. */
    fun calloc(bytes: Int): ByteBuffer

    /** Releases [buffer], made by this allocator (or a view of it starting at its first byte). */
    fun free(buffer: Buffer)
}

/**
 * Off-heap memory for runtime code (ECS-49, TLG-12 §6 slice 3), in place of LWJGL's `MemoryUtil`
 * heap helpers, which do not exist on Android. Free what you allocate here with [free], as with `memAlloc`/`memFree`.
 *
 * The allocator is chosen once, at first use: the first [NativeAllocator] registered as a `java.util.ServiceLoader`
 * service, else [DirectBufferAllocator]. The desktop registers `LwjglNativeAllocator` (`memAlloc`/`memFree`, as
 * before), so a buffer from code not migrated yet can still be freed here, and the other way round.
 */
object NativeMemory {
    val allocator: NativeAllocator by lazy { select(NativeMemory::class.java.classLoader) }

    fun alloc(bytes: Int): ByteBuffer = allocator.alloc(requireSize(bytes, 1))

    fun calloc(bytes: Int): ByteBuffer = allocator.calloc(requireSize(bytes, 1))

    fun allocFloats(count: Int): FloatBuffer = alloc(requireSize(count, Float.SIZE_BYTES)).asFloatBuffer()

    fun allocInts(count: Int): IntBuffer = alloc(requireSize(count, Int.SIZE_BYTES)).asIntBuffer()

    fun allocShorts(count: Int): ShortBuffer = alloc(requireSize(count, Short.SIZE_BYTES)).asShortBuffer()

    /** Releases [buffer] (null does nothing), made here or, on the desktop, by LWJGL's `memAlloc*`. */
    fun free(buffer: Buffer?) {
        if (buffer != null) allocator.free(buffer)
    }

    /** The first [NativeAllocator] service [loader] finds, else [DirectBufferAllocator]. */
    internal fun select(loader: ClassLoader?): NativeAllocator =
        ServiceLoader.load(NativeAllocator::class.java, loader).firstOrNull() ?: DirectBufferAllocator

    private fun requireSize(count: Int, unit: Int): Int {
        require(count >= 0) { "negative buffer size: $count" }
        return Math.multiplyExact(count, unit)
    }
}

/**
 * Pure-JVM allocator (Android, and wherever no other one is registered): `ByteBuffer.allocateDirect`, zeroed by the
 * JVM; [free] does nothing and the garbage collector reclaims the memory.
 */
object DirectBufferAllocator : NativeAllocator {
    override fun alloc(bytes: Int): ByteBuffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())

    override fun calloc(bytes: Int): ByteBuffer = alloc(bytes)

    override fun free(buffer: Buffer) = Unit
}
