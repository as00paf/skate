package com.pafoid.skate.engine.platform.memory

import org.lwjgl.system.MemoryUtil
import java.nio.Buffer
import java.nio.ByteBuffer

/**
 * The desktop's [NativeAllocator]: LWJGL's `memAlloc`/`memCalloc`/`memFree`, so [NativeMemory] behaves as the
 * `MemoryUtil` calls it replaces. Registered in `META-INF/services`; it moves to the desktop module with TLG-12 slice 2.
 */
class LwjglNativeAllocator : NativeAllocator {
    override fun alloc(bytes: Int): ByteBuffer = MemoryUtil.memAlloc(bytes)

    override fun calloc(bytes: Int): ByteBuffer = MemoryUtil.memCalloc(bytes)

    override fun free(buffer: Buffer) = MemoryUtil.memFree(buffer)
}
