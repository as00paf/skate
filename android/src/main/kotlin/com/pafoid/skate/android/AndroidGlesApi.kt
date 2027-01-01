package com.pafoid.skate.android

import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLES31
import com.pafoid.skate.engine.render.rhi.gles.GlesApi
import java.nio.ByteBuffer

object AndroidGlesApi : GlesApi {
    override val readsHeapBuffers = true

    private val one = IntArray(1)
    private val oneFloat = FloatArray(1)

    private inline fun gen(block: (IntArray) -> Unit): Int = one.also(block)[0]

    override fun getError() = GLES20.glGetError()
    override fun getString(name: Int): String? = GLES20.glGetString(name)
    override fun getStringi(name: Int, index: Int): String? = GLES30.glGetStringi(name, index)
    override fun getInteger(pname: Int) = gen { GLES20.glGetIntegerv(pname, it, 0) }
    override fun getIntegers(pname: Int, count: Int) = IntArray(count).also { if (count > 0) GLES20.glGetIntegerv(pname, it, 0) }
    override fun getFloat(pname: Int) = oneFloat.also { GLES20.glGetFloatv(pname, it, 0) }[0]

    override fun isEnabled(cap: Int) = GLES20.glIsEnabled(cap)
    override fun enable(cap: Int) = GLES20.glEnable(cap)
    override fun disable(cap: Int) = GLES20.glDisable(cap)
    override fun depthFunc(func: Int) = GLES20.glDepthFunc(func)
    override fun depthMask(write: Boolean) = GLES20.glDepthMask(write)
    override fun blendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) =
        GLES20.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
    override fun cullFace(mode: Int) = GLES20.glCullFace(mode)
    override fun polygonOffset(factor: Float, units: Float) = GLES20.glPolygonOffset(factor, units)
    override fun lineWidth(width: Float) = GLES20.glLineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = GLES20.glScissor(x, y, width, height)
    override fun viewport(x: Int, y: Int, width: Int, height: Int) = GLES20.glViewport(x, y, width, height)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GLES20.glClearColor(r, g, b, a)
    override fun clearDepthf(depth: Float) = GLES20.glClearDepthf(depth)
    override fun clear(mask: Int) = GLES20.glClear(mask)
    override fun pixelStorei(pname: Int, value: Int) = GLES20.glPixelStorei(pname, value)

    override fun genBuffer() = gen { GLES20.glGenBuffers(1, it, 0) }
    override fun deleteBuffer(buffer: Int) = GLES20.glDeleteBuffers(1, intArrayOf(buffer), 0)
    override fun bindBuffer(target: Int, buffer: Int) = GLES20.glBindBuffer(target, buffer)
    override fun bufferData(target: Int, size: Long, usage: Int) = GLES20.glBufferData(target, size.toInt(), null, usage)
    override fun bufferData(target: Int, data: ByteBuffer, usage: Int) = GLES20.glBufferData(target, data.remaining(), data, usage)
    override fun bufferSubData(target: Int, offset: Long, data: ByteBuffer) =
        GLES20.glBufferSubData(target, offset.toInt(), data.remaining(), data)
    override fun mapBufferRead(target: Int, offset: Long, size: Long): ByteBuffer? =
        GLES30.glMapBufferRange(target, offset.toInt(), size.toInt(), GLES30.GL_MAP_READ_BIT) as ByteBuffer?
    override fun unmapBuffer(target: Int) = GLES30.glUnmapBuffer(target)
    override fun bindBufferBase(target: Int, index: Int, buffer: Int) = GLES30.glBindBufferBase(target, index, buffer)
    override fun bindBufferRange(target: Int, index: Int, buffer: Int, offset: Long, size: Long) =
        GLES30.glBindBufferRange(target, index, buffer, offset.toInt(), size.toInt())

    override fun genVertexArray() = gen { GLES30.glGenVertexArrays(1, it, 0) }
    override fun deleteVertexArray(array: Int) = GLES30.glDeleteVertexArrays(1, intArrayOf(array), 0)
    override fun bindVertexArray(array: Int) = GLES30.glBindVertexArray(array)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long) =
        GLES20.glVertexAttribPointer(index, size, type, normalized, stride, offset.toInt())
    override fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Long) =
        GLES30.glVertexAttribIPointer(index, size, type, stride, offset.toInt())
    override fun enableVertexAttribArray(index: Int) = GLES20.glEnableVertexAttribArray(index)
    override fun vertexAttribDivisor(index: Int, divisor: Int) = GLES30.glVertexAttribDivisor(index, divisor)

    override fun genTexture() = gen { GLES20.glGenTextures(1, it, 0) }
    override fun deleteTexture(texture: Int) = GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
    override fun activeTexture(unit: Int) = GLES20.glActiveTexture(unit)
    override fun bindTexture(target: Int, texture: Int) = GLES20.glBindTexture(target, texture)
    override fun texParameteri(target: Int, pname: Int, value: Int) = GLES20.glTexParameteri(target, pname, value)
    override fun texParameterf(target: Int, pname: Int, value: Float) = GLES20.glTexParameterf(target, pname, value)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer?) =
        GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, data)
    override fun texImage3D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer?,
    ) = GLES30.glTexImage3D(target, level, internalFormat, width, height, depth, 0, format, type, data)
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) =
        GLES20.glTexSubImage2D(target, level, x, y, width, height, format, type, data)
    override fun texSubImage3D(
        target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer,
    ) = GLES30.glTexSubImage3D(target, level, x, y, z, width, height, depth, format, type, data)
    override fun compressedTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, data: ByteBuffer) =
        GLES20.glCompressedTexImage2D(target, level, internalFormat, width, height, 0, data.remaining(), data)
    override fun generateMipmap(target: Int) = GLES20.glGenerateMipmap(target)

    override fun genFramebuffer() = gen { GLES20.glGenFramebuffers(1, it, 0) }
    override fun deleteFramebuffer(framebuffer: Int) = GLES20.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
    override fun bindFramebuffer(target: Int, framebuffer: Int) = GLES20.glBindFramebuffer(target, framebuffer)
    override fun framebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) =
        GLES20.glFramebufferTexture2D(target, attachment, textureTarget, texture, level)
    override fun framebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) =
        GLES30.glFramebufferTextureLayer(target, attachment, texture, level, layer)
    override fun genRenderbuffer() = gen { GLES20.glGenRenderbuffers(1, it, 0) }
    override fun deleteRenderbuffer(renderbuffer: Int) = GLES20.glDeleteRenderbuffers(1, intArrayOf(renderbuffer), 0)
    override fun bindRenderbuffer(target: Int, renderbuffer: Int) = GLES20.glBindRenderbuffer(target, renderbuffer)
    override fun renderbufferStorageMultisample(
        target: Int, samples: Int, internalFormat: Int, width: Int, height: Int,
    ) = GLES30.glRenderbufferStorageMultisample(target, samples, internalFormat, width, height)
    override fun samplePosition(index: Int) =
        FloatArray(2).also { GLES31.glGetMultisamplefv(GLES31.GL_SAMPLE_POSITION, index, it, 0) }
    override fun framebufferRenderbuffer(target: Int, attachment: Int, renderbufferTarget: Int, renderbuffer: Int) =
        GLES20.glFramebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer)
    override fun checkFramebufferStatus(target: Int) = GLES20.glCheckFramebufferStatus(target)
    override fun drawBuffers(buffers: IntArray) = GLES30.glDrawBuffers(buffers.size, buffers, 0)
    override fun readBuffer(source: Int) = GLES30.glReadBuffer(source)
    override fun blitFramebuffer(
        srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int, filter: Int,
    ) = GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter)
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) =
        GLES20.glReadPixels(x, y, width, height, format, type, data)

    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, offset: Long) =
        GLES30.glReadPixels(x, y, width, height, format, type, offset.toInt())

    override fun fenceSync() = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
    override fun clientWaitSync(sync: Long, flags: Int, timeoutNanos: Long) =
        GLES30.glClientWaitSync(sync, flags, timeoutNanos)
    override fun deleteSync(sync: Long) = GLES30.glDeleteSync(sync)

    override fun createShader(type: Int) = GLES20.glCreateShader(type)
    override fun shaderSource(shader: Int, source: String) = GLES20.glShaderSource(shader, source)
    override fun compileShader(shader: Int) = GLES20.glCompileShader(shader)
    override fun getShaderi(shader: Int, pname: Int) = gen { GLES20.glGetShaderiv(shader, pname, it, 0) }
    override fun getShaderInfoLog(shader: Int): String = GLES20.glGetShaderInfoLog(shader).orEmpty()
    override fun deleteShader(shader: Int) = GLES20.glDeleteShader(shader)
    override fun createProgram() = GLES20.glCreateProgram()
    override fun attachShader(program: Int, shader: Int) = GLES20.glAttachShader(program, shader)
    override fun linkProgram(program: Int) = GLES20.glLinkProgram(program)
    override fun getProgrami(program: Int, pname: Int) = gen { GLES20.glGetProgramiv(program, pname, it, 0) }
    override fun getProgramInfoLog(program: Int): String = GLES20.glGetProgramInfoLog(program).orEmpty()
    override fun deleteProgram(program: Int) = GLES20.glDeleteProgram(program)
    override fun useProgram(program: Int) = GLES20.glUseProgram(program)
    override fun getUniformLocation(program: Int, name: String) = GLES20.glGetUniformLocation(program, name)
    override fun getUniformBlockIndex(program: Int, name: String) = GLES30.glGetUniformBlockIndex(program, name)
    override fun uniformBlockBinding(program: Int, blockIndex: Int, binding: Int) = GLES30.glUniformBlockBinding(program, blockIndex, binding)
    override fun uniform1f(location: Int, x: Float) = GLES20.glUniform1f(location, x)
    override fun uniform2f(location: Int, x: Float, y: Float) = GLES20.glUniform2f(location, x, y)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = GLES20.glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = GLES20.glUniform4f(location, x, y, z, w)
    override fun uniform1i(location: Int, x: Int) = GLES20.glUniform1i(location, x)
    override fun uniform1iv(location: Int, values: IntArray) = GLES20.glUniform1iv(location, values.size, values, 0)
    override fun uniformMatrix4fv(location: Int, values: FloatArray) = GLES20.glUniformMatrix4fv(location, values.size / 16, false, values, 0)

    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES20.glDrawArrays(mode, first, count)
    override fun drawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) = GLES30.glDrawArraysInstanced(mode, first, count, instances)
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Long) = GLES20.glDrawElements(mode, count, type, offset.toInt())
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Long, instances: Int) =
        GLES30.glDrawElementsInstanced(mode, count, type, offset.toInt(), instances)

    override fun genQuery() = gen { GLES30.glGenQueries(1, it, 0) }
    override fun deleteQuery(query: Int) = GLES30.glDeleteQueries(1, intArrayOf(query), 0)
    override fun beginQuery(target: Int, query: Int) = GLES30.glBeginQuery(target, query)
    override fun endQuery(target: Int) = GLES30.glEndQuery(target)
    override fun getQueryObjectui(query: Int, pname: Int) = gen { GLES30.glGetQueryObjectuiv(query, pname, it, 0) }
}
