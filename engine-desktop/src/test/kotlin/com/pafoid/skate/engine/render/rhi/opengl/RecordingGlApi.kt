package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * A [GlApi] with no context: it hands out names, keeps buffer contents, texture images, uniforms and the bound
 * program, and lists draws and clear depths in [calls]. Every call it does not model answers like a relaxed mock.
 */
class RecordingGlApi : GlApi by mockk(relaxed = true) {
    private var nextName = 1
    private val names = HashMap<Int, String>()
    private val boundBuffer = HashMap<Int, Int>()
    private val boundTexture = HashMap<Int, Int>()
    private var boundVertexArray = 0

    val calls = ArrayList<String>()
    val buffers = HashMap<Int, ByteArray>()
    val vertexArrays = HashMap<Int, MutableMap<Int, Int>>()

    /** (texture, image target, level) -> bytes. */
    val images = HashMap<List<Int>, ByteArray>()
    private val imageWidths = HashMap<List<Int>, Int>()
    val textureParameters = HashMap<Pair<Int, Int>, Number>()

    /** (program, location) -> value as text. */
    val uniforms = HashMap<Pair<Int, Int>, String>()
    var currentProgram = 0
        private set
    var failCompile: String? = null
    private val sources = HashMap<Int, String>()
    var framebufferBytes: ByteArray? = null
    var lastRead: Pair<Int, Int>? = null

    fun live(kind: String): Int = names.values.count { it == kind }

    private fun create(kind: String): Int = nextName++.also { names[it] = kind }

    private fun bytes(data: ByteBuffer): ByteArray = ByteArray(data.remaining()).also { data.duplicate().get(it) }

    private fun store(target: Int, offset: Long, data: ByteArray) {
        data.copyInto(buffers.getValue(boundBuffer.getValue(target)), offset.toInt())
    }

    private fun native(values: Int): ByteBuffer = ByteBuffer.allocate(values * 4).order(ByteOrder.nativeOrder())

    private fun floats(data: FloatArray): ByteArray =
        native(data.size).also { b -> data.forEach { b.putFloat(it) } }.array()

    override fun genBuffer() = create("buffer")
    override fun deleteBuffer(buffer: Int) {
        names.remove(buffer)
    }
    override fun bindBuffer(target: Int, buffer: Int) {
        if (target == Gl.ELEMENT_ARRAY_BUFFER) return
        boundBuffer[target] = buffer
    }
    override fun bufferData(target: Int, size: Long, usage: Int) {
        buffers[boundBuffer.getValue(target)] = ByteArray(size.toInt())
    }
    override fun bufferData(target: Int, data: FloatArray, usage: Int) {
        buffers[boundBuffer.getValue(target)] = floats(data)
    }
    override fun bufferData(target: Int, data: IntArray, usage: Int) {
        buffers[boundBuffer.getValue(target)] =
            native(data.size).also { b -> data.forEach { b.putInt(it) } }.array()
    }
    override fun bufferSubData(target: Int, offset: Long, data: FloatArray) = store(target, offset, floats(data))
    override fun bufferSubData(target: Int, offset: Long, data: FloatBuffer) =
        store(target, offset, floats(FloatArray(data.remaining()).also { data.duplicate().get(it) }))
    override fun bufferSubData(target: Int, offset: Long, data: ByteBuffer) = store(target, offset, bytes(data))

    override fun genVertexArray() = create("vao").also { vertexArrays[it] = HashMap() }
    override fun bindVertexArray(array: Int) {
        boundVertexArray = array
    }
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long) {
        vertexArrays.getValue(boundVertexArray)[index] = boundBuffer.getValue(Gl.ARRAY_BUFFER)
    }

    override fun genTexture() = create("texture")
    override fun bindTexture(target: Int, texture: Int) {
        boundTexture[target] = texture
    }
    override fun texParameteri(target: Int, pname: Int, value: Int) {
        textureParameters[boundTexture.getValue(target) to pname] = value
    }
    override fun texImage2D(
        target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int,
        data: ByteBuffer?,
    ) {
        val key = listOf(boundTexture.getValue(target), target, level)
        images[key] = data?.let { bytes(it) } ?: ByteArray(width * height * if (format == Gl.RED) 1 else 4)
        imageWidths[key] = width
    }
    override fun texSubImage2D(
        target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer,
    ) {
        val key = listOf(boundTexture.getValue(target), target, level)
        val region = bytes(data)
        val texel = region.size / (width * height)
        val levelWidth = imageWidths.getValue(key)
        val image = images.getValue(key)
        for (row in 0 until height) {
            region.copyInto(image, ((y + row) * levelWidth + x) * texel, row * width * texel, (row + 1) * width * texel)
        }
    }

    override fun genFramebuffer() = create("framebuffer")
    override fun checkFramebufferStatus(target: Int) = Gl.FRAMEBUFFER_COMPLETE
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        lastRead = format to type
        framebufferBytes?.let { data.put(data.position(), it, 0, minOf(it.size, data.remaining())) }
    }
    override fun clearDepthf(depth: Float) {
        calls += "clearDepth $depth"
    }

    override fun createShader(type: Int) = create("shader")
    override fun shaderSource(shader: Int, source: String) {
        sources[shader] = source
    }
    override fun getShaderi(shader: Int, pname: Int) =
        if (pname == Gl.COMPILE_STATUS && failCompile?.let { sources.getValue(shader).contains(it) } == true) {
            Gl.FALSE
        } else {
            1
        }
    override fun getShaderInfoLog(shader: Int) = "0:3: error: fake"
    override fun deleteShader(shader: Int) {
        names.remove(shader)
    }
    override fun createProgram() = create("program")
    override fun getProgrami(program: Int, pname: Int) = 1
    override fun deleteProgram(program: Int) {
        names.remove(program)
    }
    override fun useProgram(program: Int) {
        currentProgram = program
    }
    override fun getUniformLocation(program: Int, name: String) = program * 100 + name.length
    override fun uniform2f(location: Int, x: Float, y: Float) {
        uniforms[currentProgram to location] = "$x $y"
    }
    override fun uniformMatrix4fv(location: Int, values: FloatArray) {
        uniforms[currentProgram to location] = "m${values.toList()}"
    }

    override fun drawArrays(mode: Int, first: Int, count: Int) {
        calls += "draw $currentProgram vao $boundVertexArray"
    }
}
