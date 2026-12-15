package com.pafoid.skate.engine.render.rhi.gles

import java.nio.ByteBuffer

/**
 * The GL ES 3.2 calls the backend makes on the current context, named like GL without the `gl` prefix. Buffers
 * passed in are native order and read from position to limit; direct unless [readsHeapBuffers].
 */
interface GlesApi {
    /**
     * Texture data may be a heap buffer (Android's `GLES30` reads arrays). Otherwise (LWJGL) the backend copies it into
     * a direct staging buffer, which for a large texture is one large native block.
     */
    val readsHeapBuffers: Boolean get() = false

    fun getError(): Int
    fun getString(name: Int): String?
    fun getStringi(name: Int, index: Int): String?
    fun getInteger(pname: Int): Int
    /** `glGetIntegerv` into [count] values. */
    fun getIntegers(pname: Int, count: Int): IntArray
    fun getFloat(pname: Int): Float

    fun isEnabled(cap: Int): Boolean
    fun enable(cap: Int)
    fun disable(cap: Int)
    fun depthFunc(func: Int)
    fun depthMask(write: Boolean)
    fun blendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int)
    fun cullFace(mode: Int)
    fun polygonOffset(factor: Float, units: Float)
    fun lineWidth(width: Float)
    fun scissor(x: Int, y: Int, width: Int, height: Int)
    fun viewport(x: Int, y: Int, width: Int, height: Int)
    fun clearColor(r: Float, g: Float, b: Float, a: Float)
    fun clearDepthf(depth: Float)
    fun clear(mask: Int)
    fun pixelStorei(pname: Int, value: Int)

    fun genBuffer(): Int
    fun deleteBuffer(buffer: Int)
    fun bindBuffer(target: Int, buffer: Int)
    fun bufferData(target: Int, size: Long, usage: Int)
    fun bufferData(target: Int, data: ByteBuffer, usage: Int)
    fun bufferSubData(target: Int, offset: Long, data: ByteBuffer)
    fun bindBufferBase(target: Int, index: Int, buffer: Int)
    fun bindBufferRange(target: Int, index: Int, buffer: Int, offset: Long, size: Long)

    fun genVertexArray(): Int
    fun deleteVertexArray(array: Int)
    fun bindVertexArray(array: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long)
    fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Long)
    fun enableVertexAttribArray(index: Int)
    fun vertexAttribDivisor(index: Int, divisor: Int)

    fun genTexture(): Int
    fun deleteTexture(texture: Int)
    fun activeTexture(unit: Int)
    fun bindTexture(target: Int, texture: Int)
    fun texParameteri(target: Int, pname: Int, value: Int)
    fun texParameterf(target: Int, pname: Int, value: Float)
    fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer?)
    fun texImage3D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer?)
    fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer)
    fun texSubImage3D(
        target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer,
    )
    fun compressedTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, data: ByteBuffer)
    fun generateMipmap(target: Int)

    fun genFramebuffer(): Int
    fun deleteFramebuffer(framebuffer: Int)
    fun bindFramebuffer(target: Int, framebuffer: Int)
    fun framebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int)
    fun framebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int)
    fun checkFramebufferStatus(target: Int): Int
    fun drawBuffers(buffers: IntArray)
    fun readBuffer(source: Int)
    fun blitFramebuffer(
        srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int, filter: Int,
    )
    fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer)

    fun createShader(type: Int): Int
    fun shaderSource(shader: Int, source: String)
    fun compileShader(shader: Int)
    fun getShaderi(shader: Int, pname: Int): Int
    fun getShaderInfoLog(shader: Int): String
    fun deleteShader(shader: Int)
    fun createProgram(): Int
    fun attachShader(program: Int, shader: Int)
    fun linkProgram(program: Int)
    fun getProgrami(program: Int, pname: Int): Int
    fun getProgramInfoLog(program: Int): String
    fun deleteProgram(program: Int)
    fun useProgram(program: Int)
    fun getUniformLocation(program: Int, name: String): Int
    fun getUniformBlockIndex(program: Int, name: String): Int
    fun uniformBlockBinding(program: Int, blockIndex: Int, binding: Int)
    fun uniform1f(location: Int, x: Float)
    fun uniform2f(location: Int, x: Float, y: Float)
    fun uniform3f(location: Int, x: Float, y: Float, z: Float)
    fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun uniform1i(location: Int, x: Int)
    fun uniform1iv(location: Int, values: IntArray)
    /** `values.size / 16` column-major matrices. */
    fun uniformMatrix4fv(location: Int, values: FloatArray)

    fun drawArrays(mode: Int, first: Int, count: Int)
    fun drawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int)
    fun drawElements(mode: Int, count: Int, type: Int, offset: Long)
    fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Long, instances: Int)

    fun genQuery(): Int
    fun deleteQuery(query: Int)
    fun beginQuery(target: Int, query: Int)
    fun endQuery(target: Int)
    /** `glGetQueryObjectuiv`: the 32 low bits of the result (an unsigned int). */
    fun getQueryObjectui(query: Int, pname: Int): Int
}
