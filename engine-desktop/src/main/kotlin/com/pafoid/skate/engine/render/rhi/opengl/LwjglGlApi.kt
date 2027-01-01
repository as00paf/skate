package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL13
import org.lwjgl.opengl.GL14
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30
import org.lwjgl.opengl.GL31
import org.lwjgl.opengl.GL32
import org.lwjgl.opengl.GL33
import java.lang.ref.Reference
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * [GlApi] over LWJGL's desktop GL 3.3 core, on the current context. LWJGL passes buffer addresses, so each buffer
 * stays reachable until GL has read it. Java arrays go to LWJGL as they are (no staging copy). GL thread only.
 */
@Suppress("TooManyFunctions")
internal object LwjglGlApi : GlApi {
    /** One matrix upload at a time on the GL thread. */
    private val matrix: FloatBuffer = BufferUtils.createFloatBuffer(16)

    override fun getError() = GL11.glGetError()
    override fun getString(name: Int): String? = GL11.glGetString(name)
    override fun getStringi(name: Int, index: Int): String? = GL30.glGetStringi(name, index)
    override fun getInteger(pname: Int) = GL11.glGetInteger(pname)
    override fun getIntegers(pname: Int, count: Int) =
        IntArray(count).also { if (count > 0) GL11.glGetIntegerv(pname, it) }
    override fun getFloat(pname: Int) = GL11.glGetFloat(pname)

    override fun isEnabled(cap: Int) = GL11.glIsEnabled(cap)
    override fun enable(cap: Int) = GL11.glEnable(cap)
    override fun disable(cap: Int) = GL11.glDisable(cap)
    override fun depthFunc(func: Int) = GL11.glDepthFunc(func)
    override fun depthMask(write: Boolean) = GL11.glDepthMask(write)
    override fun blendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) =
        GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
    override fun cullFace(mode: Int) = GL11.glCullFace(mode)
    override fun polygonOffset(factor: Float, units: Float) = GL11.glPolygonOffset(factor, units)
    override fun lineWidth(width: Float) = GL11.glLineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = GL11.glScissor(x, y, width, height)
    override fun viewport(x: Int, y: Int, width: Int, height: Int) = GL11.glViewport(x, y, width, height)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GL11.glClearColor(r, g, b, a)

    /** GL 3.3 has `glClearDepthf` only from 4.1: the double form takes the same value. */
    override fun clearDepthf(depth: Float) = GL11.glClearDepth(depth.toDouble())
    override fun clear(mask: Int) = GL11.glClear(mask)
    override fun pixelStorei(pname: Int, value: Int) = GL11.glPixelStorei(pname, value)

    override fun genBuffer() = GL15.glGenBuffers()
    override fun deleteBuffer(buffer: Int) = GL15.glDeleteBuffers(buffer)
    override fun bindBuffer(target: Int, buffer: Int) = GL15.glBindBuffer(target, buffer)
    override fun bufferData(target: Int, size: Long, usage: Int) = GL15.glBufferData(target, size, usage)
    override fun bufferData(target: Int, data: ByteBuffer, usage: Int) {
        GL15.glBufferData(target, data, usage)
        Reference.reachabilityFence(data)
    }
    override fun bufferSubData(target: Int, offset: Long, data: ByteBuffer) {
        GL15.glBufferSubData(target, offset, data)
        Reference.reachabilityFence(data)
    }
    override fun bufferData(target: Int, data: FloatArray, usage: Int) = GL15.glBufferData(target, data, usage)
    override fun bufferData(target: Int, data: IntArray, usage: Int) = GL15.glBufferData(target, data, usage)
    override fun bufferSubData(target: Int, offset: Long, data: FloatArray) = GL15.glBufferSubData(target, offset, data)
    override fun bufferSubData(target: Int, offset: Long, data: FloatBuffer) {
        GL15.glBufferSubData(target, offset, data)
        Reference.reachabilityFence(data)
    }
    override fun mapBufferRead(target: Int, offset: Long, size: Long): ByteBuffer? =
        GL30.glMapBufferRange(target, offset, size, GL30.GL_MAP_READ_BIT)
    override fun unmapBuffer(target: Int) = GL15.glUnmapBuffer(target)
    override fun bindBufferBase(target: Int, index: Int, buffer: Int) = GL30.glBindBufferBase(target, index, buffer)
    override fun bindBufferRange(target: Int, index: Int, buffer: Int, offset: Long, size: Long) =
        GL30.glBindBufferRange(target, index, buffer, offset, size)

    override fun genVertexArray() = GL30.glGenVertexArrays()
    override fun deleteVertexArray(array: Int) = GL30.glDeleteVertexArrays(array)
    override fun bindVertexArray(array: Int) = GL30.glBindVertexArray(array)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long) =
        GL20.glVertexAttribPointer(index, size, type, normalized, stride, offset)
    override fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Long) =
        GL30.glVertexAttribIPointer(index, size, type, stride, offset)
    override fun enableVertexAttribArray(index: Int) = GL20.glEnableVertexAttribArray(index)
    override fun vertexAttribDivisor(index: Int, divisor: Int) = GL33.glVertexAttribDivisor(index, divisor)

    override fun genTexture() = GL11.glGenTextures()
    override fun deleteTexture(texture: Int) = GL11.glDeleteTextures(texture)
    override fun activeTexture(unit: Int) = GL13.glActiveTexture(unit)
    override fun bindTexture(target: Int, texture: Int) = GL11.glBindTexture(target, texture)
    override fun texParameteri(target: Int, pname: Int, value: Int) = GL11.glTexParameteri(target, pname, value)
    override fun texParameterf(target: Int, pname: Int, value: Float) = GL11.glTexParameterf(target, pname, value)
    override fun texImage2D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int,
        data: ByteBuffer?,
    ) {
        GL11.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun texImage3D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, type: Int,
        data: ByteBuffer?,
    ) {
        GL12.glTexImage3D(target, level, internalFormat, width, height, depth, 0, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun texSubImage2D(
        target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer,
    ) {
        GL11.glTexSubImage2D(target, level, x, y, width, height, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun texSubImage3D(
        target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int,
        data: ByteBuffer,
    ) {
        GL12.glTexSubImage3D(target, level, x, y, z, width, height, depth, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun compressedTexImage2D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, data: ByteBuffer,
    ) {
        GL13.glCompressedTexImage2D(target, level, internalFormat, width, height, 0, data)
        Reference.reachabilityFence(data)
    }
    override fun generateMipmap(target: Int) = GL30.glGenerateMipmap(target)

    override fun genFramebuffer() = GL30.glGenFramebuffers()
    override fun deleteFramebuffer(framebuffer: Int) = GL30.glDeleteFramebuffers(framebuffer)
    override fun bindFramebuffer(target: Int, framebuffer: Int) = GL30.glBindFramebuffer(target, framebuffer)
    override fun framebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) =
        GL30.glFramebufferTexture2D(target, attachment, textureTarget, texture, level)
    override fun framebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) =
        GL30.glFramebufferTextureLayer(target, attachment, texture, level, layer)
    override fun genRenderbuffer() = GL30.glGenRenderbuffers()
    override fun deleteRenderbuffer(renderbuffer: Int) = GL30.glDeleteRenderbuffers(renderbuffer)
    override fun bindRenderbuffer(target: Int, renderbuffer: Int) = GL30.glBindRenderbuffer(target, renderbuffer)
    override fun renderbufferStorageMultisample(
        target: Int, samples: Int, internalFormat: Int, width: Int, height: Int,
    ) = GL30.glRenderbufferStorageMultisample(target, samples, internalFormat, width, height)
    override fun samplePosition(index: Int) =
        FloatArray(2).also { GL32.glGetMultisamplefv(GL32.GL_SAMPLE_POSITION, index, it) }
    override fun framebufferRenderbuffer(target: Int, attachment: Int, renderbufferTarget: Int, renderbuffer: Int) =
        GL30.glFramebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer)
    override fun checkFramebufferStatus(target: Int) = GL30.glCheckFramebufferStatus(target)
    override fun drawBuffers(buffers: IntArray) = GL20.glDrawBuffers(buffers)
    override fun readBuffer(source: Int) = GL11.glReadBuffer(source)
    override fun blitFramebuffer(
        srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int,
        filter: Int,
    ) = GL30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter)
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        GL11.glReadPixels(x, y, width, height, format, type, data)
        Reference.reachabilityFence(data)
    }

    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, offset: Long) =
        GL11.glReadPixels(x, y, width, height, format, type, offset)

    override fun fenceSync() = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
    override fun clientWaitSync(sync: Long, flags: Int, timeoutNanos: Long) =
        GL32.glClientWaitSync(sync, flags, timeoutNanos)
    override fun deleteSync(sync: Long) = GL32.glDeleteSync(sync)

    override fun createShader(type: Int) = GL20.glCreateShader(type)
    override fun shaderSource(shader: Int, source: String) = GL20.glShaderSource(shader, source)
    override fun compileShader(shader: Int) = GL20.glCompileShader(shader)
    override fun getShaderi(shader: Int, pname: Int) = GL20.glGetShaderi(shader, pname)
    override fun getShaderInfoLog(shader: Int): String = GL20.glGetShaderInfoLog(shader)
    override fun deleteShader(shader: Int) = GL20.glDeleteShader(shader)
    override fun createProgram() = GL20.glCreateProgram()
    override fun attachShader(program: Int, shader: Int) = GL20.glAttachShader(program, shader)
    override fun linkProgram(program: Int) = GL20.glLinkProgram(program)
    override fun getProgrami(program: Int, pname: Int) = GL20.glGetProgrami(program, pname)
    override fun getProgramInfoLog(program: Int): String = GL20.glGetProgramInfoLog(program)
    override fun deleteProgram(program: Int) = GL20.glDeleteProgram(program)
    override fun useProgram(program: Int) = GL20.glUseProgram(program)
    override fun getUniformLocation(program: Int, name: String) = GL20.glGetUniformLocation(program, name)
    override fun getUniformBlockIndex(program: Int, name: String) = GL31.glGetUniformBlockIndex(program, name)
    override fun uniformBlockBinding(program: Int, blockIndex: Int, binding: Int) =
        GL31.glUniformBlockBinding(program, blockIndex, binding)
    override fun uniform1f(location: Int, x: Float) = GL20.glUniform1f(location, x)
    override fun uniform2f(location: Int, x: Float, y: Float) = GL20.glUniform2f(location, x, y)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = GL20.glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) =
        GL20.glUniform4f(location, x, y, z, w)
    override fun uniform1i(location: Int, x: Int) = GL20.glUniform1i(location, x)
    override fun uniform1iv(location: Int, values: IntArray) = GL20.glUniform1iv(location, values)

    /** A single matrix goes through one reused direct buffer; arrays of them go to LWJGL as the Java array. */
    override fun uniformMatrix4fv(location: Int, values: FloatArray) {
        if (values.size == 16) {
            matrix.clear()
            matrix.put(values).flip()
            GL20.glUniformMatrix4fv(location, false, matrix)
        } else {
            GL20.glUniformMatrix4fv(location, false, values)
        }
    }

    override fun drawArrays(mode: Int, first: Int, count: Int) = GL11.glDrawArrays(mode, first, count)
    override fun drawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) =
        GL31.glDrawArraysInstanced(mode, first, count, instances)
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Long) =
        GL11.glDrawElements(mode, count, type, offset)
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Long, instances: Int) =
        GL31.glDrawElementsInstanced(mode, count, type, offset, instances)

    override fun genQuery() = GL15.glGenQueries()
    override fun deleteQuery(query: Int) = GL15.glDeleteQueries(query)
    override fun beginQuery(target: Int, query: Int) = GL15.glBeginQuery(target, query)
    override fun endQuery(target: Int) = GL15.glEndQuery(target)
    override fun getQueryObjectui(query: Int, pname: Int) = GL15.glGetQueryObjecti(query, pname)
}
