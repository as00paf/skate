package com.pafoid.skate.engine.utils.testing

import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.io.File
import java.nio.ByteBuffer

object FrameCapture {

    /** Null [target] is the window's back buffer. */
    fun capture(width: Int, height: Int, filePath: String, target: RhiRenderTarget? = null, device: RhiDevice = RhiContext.require()) {
        val components = 4 // RGBA
        val buffer: ByteBuffer = NativeMemory.alloc(width * height * components)
        
        device.readPixels(target, 0, IntRect(0, 0, width, height), PixelFormat.RGBA8, buffer)
        
        // OpenGL's origin is at the bottom-left.
        val flippedBuffer: ByteBuffer = NativeMemory.alloc(width * height * components)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val srcPos = (y * width + x) * components
                val destPos = ((height - 1 - y) * width + x) * components
                
                flippedBuffer.put(destPos, buffer.get(srcPos))
                flippedBuffer.put(destPos + 1, buffer.get(srcPos + 1))
                flippedBuffer.put(destPos + 2, buffer.get(srcPos + 2))
                flippedBuffer.put(destPos + 3, buffer.get(srcPos + 3))
            }
        }

        val parentDir = File(filePath).parentFile
        if (parentDir != null && !parentDir.exists()) {
            parentDir.mkdirs()
        }

        stbi_write_png(filePath, width, height, components, flippedBuffer, width * components)
        
        NativeMemory.free(buffer)
        NativeMemory.free(flippedBuffer)
    }
}
