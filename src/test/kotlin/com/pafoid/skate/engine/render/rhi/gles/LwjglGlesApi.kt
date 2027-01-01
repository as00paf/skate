package com.pafoid.skate.engine.render.rhi.gles

import org.lwjgl.opengles.GLES20
import org.lwjgl.opengles.GLES30
import org.lwjgl.opengles.GLES31
import java.lang.ref.Reference
import java.nio.ByteBuffer

object LwjglGlesApi : GlesApi {
    override fun getError() = GLES20.glGetError()
    override fun getString(name: Int): String? = GLES20.glGetString(name)
    override fun getStringi(name: Int, index: Int): String? = GLES30.glGetStringi(name, index)
    override fun getInteger(pname: Int) = GLES20.glGetInteger(pname)
    override fun getIntegers(pname: Int, count: Int) = IntArray(count).also { if (count > 0) GLES20.glGetIntegerv(pname, it) }
    override fun getFloat(pname: Int) = GLES20.glGetFloat(pname)

    override fun isEnabled(cap: Int) = GLES20.glIsEnabled(cap)
    override fun enable(cap: Int) = GLES20.glEnable(cap)
    override fun disable(cap: Int) = GLES20.glDisable(cap)
    override fun depthFunc(func: Int) = GLES20.glDepthFunc(func)
    override fun depthMask(write: Boolean) = GLES20.glDepthMask(write)
    override fun blendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) = GLES20.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
    override fun cullFace(mode: Int) = GLES20.glCullFace(mode)
    override fun polygonOffset(factor: Float, units: Float) = GLES20.glPolygonOffset(factor, units)
    override fun lineWidth(width: Float) = GLES20.glLineWidth(width)
    override fun scissor(x: Int, y: Int, width: Int, height: Int) = GLES20.glScissor(x, y, width, height)
    override fun viewport(x: Int, y: Int, width: Int, height: Int) = GLES20.glViewport(x, y, width, height)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GLES20.glClearColor(r, g, b, a)
    override fun clearDepthf(depth: Float) = GLES20.glClearDepthf(depth)
    override fun clear(mask: Int) = GLES20.glClear(mask)
    override fun pixelStorei(pname: Int, value: Int) = GLES20.glPixelStorei(pname, value)

    override fun genBuffer() = GLES20.glGenBuffers()
    override fun deleteBuffer(buffer: Int) = GLES20.glDeleteBuffers(buffer)
    override fun bindBuffer(target: Int, buffer: Int) = GLES20.glBindBuffer(target, buffer)
    override fun bufferData(target: Int, size: Long, usage: Int) = GLES20.glBufferData(target, size, usage)
    override fun bufferData(target: Int, data: ByteBuffer, usage: Int) {
        GLES20.glBufferData(target, data, usage)
        Reference.reachabilityFence(data)
    }
    override fun bufferSubData(target: Int, offset: Long, data: ByteBuffer) {
        GLES20.glBufferSubData(target, offset, data)
        Reference.reachabilityFence(data)
    }
    override fun mapBufferRead(target: Int, offset: Long, size: Long): ByteBuffer? =
        GLES30.glMapBufferRange(target, offset, size, GLES30.GL_MAP_READ_BIT)
    override fun unmapBuffer(target: Int) = GLES30.glUnmapBuffer(target)
    override fun bindBufferBase(target: Int, index: Int, buffer: Int) = GLES30.glBindBufferBase(target, index, buffer)
    override fun bindBufferRange(target: Int, index: Int, buffer: Int, offset: Long, size: Long) =
        GLES30.glBindBufferRange(target, index, buffer, offset, size)

    override fun genVertexArray() = GLES30.glGenVertexArrays()
    override fun deleteVertexArray(array: Int) = GLES30.glDeleteVertexArrays(array)
    override fun bindVertexArray(array: Int) = GLES30.glBindVertexArray(array)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long) =
        GLES20.glVertexAttribPointer(index, size, type, normalized, stride, offset)
    override fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Long) =
        GLES30.glVertexAttribIPointer(index, size, type, stride, offset)
    override fun enableVertexAttribArray(index: Int) = GLES20.glEnableVertexAttribArray(index)
    override fun vertexAttribDivisor(index: Int, divisor: Int) = GLES30.glVertexAttribDivisor(index, divisor)

    override fun genTexture() = GLES20.glGenTextures()
    override fun deleteTexture(texture: Int) = GLES20.glDeleteTextures(texture)
    override fun activeTexture(unit: Int) = GLES20.glActiveTexture(unit)
    override fun bindTexture(target: Int, texture: Int) = GLES20.glBindTexture(target, texture)
    override fun texParameteri(target: Int, pname: Int, value: Int) = GLES20.glTexParameteri(target, pname, value)
    override fun texParameterf(target: Int, pname: Int, value: Float) = GLES20.glTexParameterf(target, pname, value)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer?) {
        GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, data)
        Reference.reachabilityFence(data)
    }

    override fun compressedTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, data: ByteBuffer) {
        GLES20.glCompressedTexImage2D(target, level, internalFormat, width, height, 0, data)
        Reference.reachabilityFence(data)
    }
    override fun texImage3D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer?,
    ) {
        GLES30.glTexImage3D(target, level, internalFormat, width, height, depth, 0, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        GLES20.glTexSubImage2D(target, level, x, y, width, height, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun texSubImage3D(
        target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer,
    ) {
        GLES30.glTexSubImage3D(target, level, x, y, z, width, height, depth, format, type, data)
        Reference.reachabilityFence(data)
    }
    override fun generateMipmap(target: Int) = GLES20.glGenerateMipmap(target)

    override fun genFramebuffer() = GLES20.glGenFramebuffers()
    override fun deleteFramebuffer(framebuffer: Int) = GLES20.glDeleteFramebuffers(framebuffer)
    override fun bindFramebuffer(target: Int, framebuffer: Int) = GLES20.glBindFramebuffer(target, framebuffer)
    override fun framebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) =
        GLES20.glFramebufferTexture2D(target, attachment, textureTarget, texture, level)
    override fun framebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) =
        GLES30.glFramebufferTextureLayer(target, attachment, texture, level, layer)
    override fun genRenderbuffer() = GLES20.glGenRenderbuffers()
    override fun deleteRenderbuffer(renderbuffer: Int) = GLES20.glDeleteRenderbuffers(renderbuffer)
    override fun bindRenderbuffer(target: Int, renderbuffer: Int) = GLES20.glBindRenderbuffer(target, renderbuffer)
    override fun renderbufferStorageMultisample(
        target: Int, samples: Int, internalFormat: Int, width: Int, height: Int,
    ) = GLES30.glRenderbufferStorageMultisample(target, samples, internalFormat, width, height)
    override fun samplePosition(index: Int) =
        FloatArray(2).also { GLES31.glGetMultisamplefv(GLES31.GL_SAMPLE_POSITION, index, it) }
    override fun framebufferRenderbuffer(target: Int, attachment: Int, renderbufferTarget: Int, renderbuffer: Int) =
        GLES20.glFramebufferRenderbuffer(target, attachment, renderbufferTarget, renderbuffer)
    override fun checkFramebufferStatus(target: Int) = GLES20.glCheckFramebufferStatus(target)
    override fun drawBuffers(buffers: IntArray) = GLES30.glDrawBuffers(buffers)
    override fun readBuffer(source: Int) = GLES30.glReadBuffer(source)
    override fun blitFramebuffer(
        srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int, filter: Int,
    ) = GLES30.glBlitFramebuffer(srcX0, srcY0, srcX1, srcY1, dstX0, dstY0, dstX1, dstY1, mask, filter)
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        GLES20.glReadPixels(x, y, width, height, format, type, data)
        Reference.reachabilityFence(data)
    }

    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, offset: Long) =
        GLES20.glReadPixels(x, y, width, height, format, type, offset)

    override fun fenceSync() = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
    override fun clientWaitSync(sync: Long, flags: Int, timeoutNanos: Long) =
        GLES30.glClientWaitSync(sync, flags, timeoutNanos)
    override fun deleteSync(sync: Long) = GLES30.glDeleteSync(sync)

    override fun createShader(type: Int) = GLES20.glCreateShader(type)
    override fun shaderSource(shader: Int, source: String) = GLES20.glShaderSource(shader, source)
    override fun compileShader(shader: Int) = GLES20.glCompileShader(shader)
    override fun getShaderi(shader: Int, pname: Int) = GLES20.glGetShaderi(shader, pname)
    override fun getShaderInfoLog(shader: Int): String = GLES20.glGetShaderInfoLog(shader)
    override fun deleteShader(shader: Int) = GLES20.glDeleteShader(shader)
    override fun createProgram() = GLES20.glCreateProgram()
    override fun attachShader(program: Int, shader: Int) = GLES20.glAttachShader(program, shader)
    override fun linkProgram(program: Int) = GLES20.glLinkProgram(program)
    override fun getProgrami(program: Int, pname: Int) = GLES20.glGetProgrami(program, pname)
    override fun getProgramInfoLog(program: Int): String = GLES20.glGetProgramInfoLog(program)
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
    override fun uniform1iv(location: Int, values: IntArray) = GLES20.glUniform1iv(location, values)
    override fun uniformMatrix4fv(location: Int, values: FloatArray) = GLES20.glUniformMatrix4fv(location, false, values)

    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES20.glDrawArrays(mode, first, count)
    override fun drawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) = GLES30.glDrawArraysInstanced(mode, first, count, instances)
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Long) = GLES20.glDrawElements(mode, count, type, offset)
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Long, instances: Int) =
        GLES30.glDrawElementsInstanced(mode, count, type, offset, instances)

    override fun genQuery() = GLES30.glGenQueries()
    override fun deleteQuery(query: Int) = GLES30.glDeleteQueries(query)
    override fun beginQuery(target: Int, query: Int) = GLES30.glBeginQuery(target, query)
    override fun endQuery(target: Int) = GLES30.glEndQuery(target)
    override fun getQueryObjectui(query: Int, pname: Int) = GLES30.glGetQueryObjectui(query, pname)
}
