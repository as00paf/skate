package com.pafoid.skate.engine.render.rhi.gles

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A growable direct buffer for uploads from arrays and for readback conversions. */
internal class GlesStaging {
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(INITIAL).order(ByteOrder.nativeOrder())

    /** The buffer, cleared, with [bytes] bytes from position 0; valid until the next call. */
    fun take(bytes: Int): ByteBuffer {
        if (buffer.capacity() < bytes) {
            buffer = ByteBuffer.allocateDirect(maxOf(bytes, buffer.capacity() * 2)).order(ByteOrder.nativeOrder())
        }
        buffer.clear().limit(bytes)
        return buffer
    }

    private companion object {
        const val INITIAL = 64 * 1024
    }
}
