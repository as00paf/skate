package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.testing.orFail
import java.nio.ByteBuffer

/** [loseContext] drops every object like a destroyed EGL context; later uses of the old names go to [stale]. */
class FakeGlesApi(
    private val version: String = "OpenGL ES 3.2 Fake",
    private val extensions: List<String> = emptyList(),
    private val driverFormats: List<Int> = ALL_BLOCK_FORMATS,
    /** Listed but answered with GL_INVALID_ENUM, like the Intel Arc driver's ASTC. */
    private val refusedFormats: Set<Int> = emptySet(),
) : GlesApi {
    private var error = Gl.NO_ERROR

    override var readsHeapBuffers = false

    /** Whether each texImage2D's data was a direct buffer (null: no data). */
    val texImageDirect = ArrayList<Boolean?>()

    private var nextName = 1
    private val names = HashMap<Int, String>()

    val stale = ArrayList<String>()

    val buffers = HashMap<Int, ByteArray>()
    private val boundBuffer = HashMap<Int, Int>()

    /** (texture, image target, level, layer) -> bytes; null for storage without contents. */
    val images = HashMap<List<Int>, ByteArray?>()

    /** (texture, level) -> compressed internal format. */
    val compressedFormats = HashMap<List<Int>, Int>()

    /** (texture, level) -> internal format of texImage2D. */
    val internalFormats = HashMap<List<Int>, Int>()

    /** (texture, image target, level) -> (width, height) of the texImage2D, to place texSubImage2D rows. */
    private val imageSizes = HashMap<List<Int>, Pair<Int, Int>>()

    /** What readPixels writes, from the start of the buffer; the last read's format and type. */
    var framebufferBytes: ByteArray? = null
    var lastRead: Pair<Int, Int>? = null
    /** What IMPLEMENTATION_COLOR_READ_FORMAT and _TYPE answer. */
    var implementationRead: Pair<Int, Int> = Gl.RGBA to Gl.UNSIGNED_BYTE
    /** The query answers GL_INVALID_OPERATION and leaves the value untouched, like the Android emulator. */
    var refuseImplementationRead = false
    var implementationQueries = 0
    val mipmapsGenerated = ArrayList<Int>()
    private val boundTexture = HashMap<Int, Int>()
    val textureParameters = HashMap<Pair<Int, Int>, Number>()

    /** VAO -> (location -> buffer). */
    val vertexArrays = HashMap<Int, MutableMap<Int, Int>>()
    val elementBuffers = HashMap<Int, Int>()
    private var boundVertexArray = 0

    val framebuffers = HashMap<Int, MutableMap<Int, Int>>()
    private var boundFramebuffer = 0

    val sources = HashMap<Int, String>()
    var currentProgram = 0
        private set

    /** (program, location) -> value as text. */
    val uniforms = HashMap<Pair<Int, Int>, String>()

    /** (program, block index) -> binding. */
    val blockBindings = HashMap<Pair<Int, Int>, Int>()
    val calls = ArrayList<String>()
    var failCompile: String? = null

    fun loseContext() {
        names.clear()
        buffers.clear(); boundBuffer.clear(); images.clear(); imageSizes.clear(); compressedFormats.clear(); boundTexture.clear(); textureParameters.clear()
        vertexArrays.clear(); elementBuffers.clear(); framebuffers.clear(); sources.clear(); uniforms.clear(); blockBindings.clear()
        boundVertexArray = 0; boundFramebuffer = 0; currentProgram = 0
    }

    fun live(kind: String): Int = names.values.count { it == kind }

    private fun create(kind: String): Int = nextName++.also { names[it] = kind }

    private fun use(kind: String, name: Int) {
        if (name != 0 && names[name] != kind) stale += "$kind $name"
    }

    private fun delete(kind: String, name: Int) {
        use(kind, name)
        names.remove(name)
    }

    private fun bytes(data: ByteBuffer?): ByteArray? = data?.let { ByteArray(it.remaining()).also { a -> it.duplicate().get(a) } }

    override fun getError() = error.also { error = Gl.NO_ERROR }
    override fun isEnabled(cap: Int): Boolean {
        calls += "isEnabled $cap"
        if (cap == Gles.DEBUG_OUTPUT && !version.contains("3.2") && "GL_KHR_debug" !in extensions) {
            error = Gl.INVALID_ENUM
        }
        return false
    }
    override fun getString(name: Int): String? = when (name) {
        Gl.VERSION -> version
        Gl.RENDERER -> "Fake"
        else -> null
    }
    override fun getStringi(name: Int, index: Int): String? = extensions.getOrNull(index)
    override fun getIntegers(pname: Int, count: Int): IntArray =
        if (pname == Gl.COMPRESSED_TEXTURE_FORMATS) driverFormats.take(count).toIntArray() else IntArray(count)
    override fun getInteger(pname: Int) = when (pname) {
        Gl.NUM_EXTENSIONS -> extensions.size
        Gl.NUM_COMPRESSED_TEXTURE_FORMATS -> driverFormats.size
        Gl.MAX_TEXTURE_SIZE -> 4096
        Gl.MAX_ARRAY_TEXTURE_LAYERS -> 256
        Gl.FRAMEBUFFER -> boundFramebuffer
        Gles.IMPLEMENTATION_COLOR_READ_FORMAT, Gles.IMPLEMENTATION_COLOR_READ_TYPE -> {
            implementationQueries++
            when {
                refuseImplementationRead -> 1.also { error = Gl.INVALID_OPERATION }
                pname == Gles.IMPLEMENTATION_COLOR_READ_FORMAT -> implementationRead.first
                else -> implementationRead.second
            }
        }
        else -> 0
    }
    override fun getFloat(pname: Int) = 16f

    override fun enable(cap: Int) { calls += "enable $cap" }
    override fun disable(cap: Int) { calls += "disable $cap" }
    override fun depthFunc(func: Int) {}
    override fun depthMask(write: Boolean) {}
    override fun blendFuncSeparate(srcRgb: Int, dstRgb: Int, srcAlpha: Int, dstAlpha: Int) { calls += "blend $srcRgb $dstRgb" }
    override fun cullFace(mode: Int) {}
    override fun polygonOffset(factor: Float, units: Float) {}
    override fun lineWidth(width: Float) {}
    override fun scissor(x: Int, y: Int, width: Int, height: Int) {}
    override fun viewport(x: Int, y: Int, width: Int, height: Int) {}
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) {}
    override fun clearDepthf(depth: Float) { calls += "clearDepth $depth" }
    override fun clear(mask: Int) {}
    override fun pixelStorei(pname: Int, value: Int) {}

    override fun genBuffer() = create("buffer")
    override fun deleteBuffer(buffer: Int) { delete("buffer", buffer); buffers.remove(buffer) }
    override fun bindBuffer(target: Int, buffer: Int) {
        use("buffer", buffer)
        if (target == Gl.ELEMENT_ARRAY_BUFFER) {
            elementBuffers[boundVertexArray] = buffer
        } else {
            boundBuffer[target] = buffer
        }
    }
    override fun bufferData(target: Int, size: Long, usage: Int) { buffers[boundBuffer.getValue(target)] = ByteArray(size.toInt()) }
    override fun bufferData(target: Int, data: ByteBuffer, usage: Int) { buffers[boundBuffer.getValue(target)] = bytes(data).orFail() }
    override fun bufferSubData(target: Int, offset: Long, data: ByteBuffer) {
        val b = bytes(data).orFail()
        b.copyInto(buffers.getValue(boundBuffer.getValue(target)), offset.toInt())
    }
    override fun bindBufferBase(target: Int, index: Int, buffer: Int) = use("buffer", buffer)
    override fun bindBufferRange(target: Int, index: Int, buffer: Int, offset: Long, size: Long) = use("buffer", buffer)

    override fun genVertexArray() = create("vao").also { vertexArrays[it] = HashMap() }
    override fun deleteVertexArray(array: Int) = delete("vao", array)
    override fun bindVertexArray(array: Int) { use("vao", array); boundVertexArray = array }
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Long) {
        vertexArrays.getValue(boundVertexArray)[index] = boundBuffer.getValue(Gl.ARRAY_BUFFER)
    }
    override fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Long) {
        vertexArrays.getValue(boundVertexArray)[index] = boundBuffer.getValue(Gl.ARRAY_BUFFER)
    }
    override fun enableVertexAttribArray(index: Int) {}
    override fun vertexAttribDivisor(index: Int, divisor: Int) {}

    override fun genTexture() = create("texture")
    override fun deleteTexture(texture: Int) = delete("texture", texture)
    override fun activeTexture(unit: Int) {}
    override fun bindTexture(target: Int, texture: Int) { use("texture", texture); boundTexture[target] = texture }
    override fun texParameteri(target: Int, pname: Int, value: Int) { textureParameters[boundTexture.getValue(target) to pname] = value }
    override fun texParameterf(target: Int, pname: Int, value: Float) { textureParameters[boundTexture.getValue(target) to pname] = value }
    private fun bound2D(target: Int) = boundTexture.getValue(if (target in CUBE_FACES) Gl.TEXTURE_CUBE_MAP else target)
    override fun texImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer?) {
        val texture = bound2D(target)
        calls += "texImage2D $texture $target $level"
        texImageDirect += data?.isDirect
        images[listOf(texture, target, level, 0)] = bytes(data)
        imageSizes[listOf(texture, target, level)] = width to height
        internalFormats[listOf(texture, level)] = internalFormat
    }
    override fun compressedTexImage2D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, data: ByteBuffer) {
        if (internalFormat in refusedFormats || internalFormat !in driverFormats) {
            error = Gl.INVALID_ENUM
            return
        }
        calls += "compressedTexImage2D ${bound2D(target)} $target $level"
        images[listOf(bound2D(target), target, level, 0)] = bytes(data)
        compressedFormats[listOf(bound2D(target), level)] = internalFormat
    }
    override fun texImage3D(target: Int, level: Int, internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer?) {
        calls += "texImage3D ${boundTexture.getValue(target)} $target $level"
        for (layer in 0 until depth) images[listOf(boundTexture.getValue(target), target, level, layer)] = null
    }
    override fun texSubImage2D(target: Int, level: Int, x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        val texture = bound2D(target)
        calls += "texSubImage2D $texture $level $x $y $width $height"
        val key = listOf(texture, target, level, 0)
        val size = imageSizes[listOf(texture, target, level)]
        if (key !in images || size == null) {
            error = Gl.INVALID_OPERATION
            return
        }
        val (levelWidth, levelHeight) = size
        if (x + width > levelWidth || y + height > levelHeight) {
            error = INVALID_VALUE
            return
        }
        val region = bytes(data).orFail()
        val texel = region.size / (width * height)
        val image = images[key] ?: ByteArray(levelWidth * levelHeight * texel).also { images[key] = it }
        for (row in 0 until height) region.copyInto(image, ((y + row) * levelWidth + x) * texel, row * width * texel, (row + 1) * width * texel)
    }
    override fun texSubImage3D(target: Int, level: Int, x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, type: Int, data: ByteBuffer) {
        images[listOf(boundTexture.getValue(target), target, level, z)] = bytes(data)
    }
    override fun generateMipmap(target: Int) { mipmapsGenerated += boundTexture.getValue(target) }

    override fun genFramebuffer() = create("framebuffer").also { framebuffers[it] = HashMap() }
    override fun deleteFramebuffer(framebuffer: Int) = delete("framebuffer", framebuffer)
    override fun bindFramebuffer(target: Int, framebuffer: Int) { use("framebuffer", framebuffer); boundFramebuffer = framebuffer }
    override fun framebufferTexture2D(target: Int, attachment: Int, textureTarget: Int, texture: Int, level: Int) {
        use("texture", texture); framebuffers.getValue(boundFramebuffer)[attachment] = texture
    }
    override fun framebufferTextureLayer(target: Int, attachment: Int, texture: Int, level: Int, layer: Int) {
        use("texture", texture); framebuffers.getValue(boundFramebuffer)[attachment] = texture
    }
    override fun genRenderbuffer() = create("renderbuffer")
    override fun deleteRenderbuffer(renderbuffer: Int) = delete("renderbuffer", renderbuffer)
    override fun bindRenderbuffer(target: Int, renderbuffer: Int) = use("renderbuffer", renderbuffer)
    override fun renderbufferStorageMultisample(target: Int, samples: Int, internalFormat: Int, width: Int, height: Int) {
        calls += "renderbuffer ${samples}x $internalFormat ${width}x$height"
    }
    override fun samplePosition(index: Int) = floatArrayOf(0.5f, 0.5f)
    override fun framebufferRenderbuffer(target: Int, attachment: Int, renderbufferTarget: Int, renderbuffer: Int) {
        use("renderbuffer", renderbuffer)
        framebuffers.getValue(boundFramebuffer)[attachment] = renderbuffer
    }
    override fun checkFramebufferStatus(target: Int) = Gl.FRAMEBUFFER_COMPLETE
    override fun drawBuffers(buffers: IntArray) {}
    override fun readBuffer(source: Int) {}
    override fun blitFramebuffer(srcX0: Int, srcY0: Int, srcX1: Int, srcY1: Int, dstX0: Int, dstY0: Int, dstX1: Int, dstY1: Int, mask: Int, filter: Int) {}
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ByteBuffer) {
        lastRead = format to type
        framebufferBytes?.let { data.put(data.position(), it, 0, minOf(it.size, data.remaining())) }
    }

    /** Buffer reads copy [framebufferBytes] into the bound pack buffer. */
    override fun readPixels(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, offset: Long) {
        lastRead = format to type
        val buffer = boundBuffer.getValue(Gl.PIXEL_PACK_BUFFER)
        use("buffer", buffer)
        framebufferBytes?.let { it.copyInto(buffers.getValue(buffer), offset.toInt()) }
    }
    override fun mapBufferRead(target: Int, offset: Long, size: Long): ByteBuffer? =
        ByteBuffer.wrap(buffers.getValue(boundBuffer.getValue(target)), offset.toInt(), size.toInt()).slice()
    override fun unmapBuffer(target: Int) = true

    /** Fences that [clientWaitSync] still answers with a timeout, unless it waits. */
    var gpuBusy = false
    val fences = HashSet<Long>()
    override fun fenceSync() = create("sync").toLong().also { fences += it }
    override fun clientWaitSync(sync: Long, flags: Int, timeoutNanos: Long) =
        if (gpuBusy && timeoutNanos == 0L) Gl.TIMEOUT_EXPIRED else Gl.CONDITION_SATISFIED
    override fun deleteSync(sync: Long) {
        fences -= sync
        delete("sync", sync.toInt())
    }

    override fun createShader(type: Int) = create("shader")
    override fun shaderSource(shader: Int, source: String) { use("shader", shader); sources[shader] = source }
    override fun compileShader(shader: Int) {}
    override fun getShaderi(shader: Int, pname: Int) =
        if (pname == Gl.COMPILE_STATUS && failCompile?.let { it in sources.getValue(shader) } == true) {
            Gl.FALSE
        } else {
            1
        }
    override fun getShaderInfoLog(shader: Int) = "0:3: error: fake"
    override fun deleteShader(shader: Int) = delete("shader", shader)
    override fun createProgram() = create("program")
    override fun attachShader(program: Int, shader: Int) { use("program", program); use("shader", shader) }
    override fun linkProgram(program: Int) = use("program", program)
    override fun getProgrami(program: Int, pname: Int) = 1
    override fun getProgramInfoLog(program: Int) = ""
    override fun deleteProgram(program: Int) = delete("program", program)
    override fun useProgram(program: Int) { use("program", program); currentProgram = program }
    override fun getUniformLocation(program: Int, name: String): Int { use("program", program); return if (name.startsWith("missing")) -1 else program * 100 + name.length }
    override fun getUniformBlockIndex(program: Int, name: String) = if (name.startsWith("missing")) Gl.INVALID_INDEX else name.length
    override fun uniformBlockBinding(program: Int, blockIndex: Int, binding: Int) { use("program", program); blockBindings[program to blockIndex] = binding }
    private fun uniform(location: Int, value: String) { uniforms[currentProgram to location] = value }
    override fun uniform1f(location: Int, x: Float) = uniform(location, "$x")
    override fun uniform2f(location: Int, x: Float, y: Float) = uniform(location, "$x $y")
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = uniform(location, "$x $y $z")
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = uniform(location, "$x $y $z $w")
    override fun uniform1i(location: Int, x: Int) = uniform(location, "i$x")
    override fun uniform1iv(location: Int, values: IntArray) = uniform(location, "iv${values.toList()}")
    override fun uniformMatrix4fv(location: Int, values: FloatArray) = uniform(location, "m${values.toList()}")

    override fun drawArrays(mode: Int, first: Int, count: Int) { calls += "draw $currentProgram vao $boundVertexArray" }
    override fun drawArraysInstanced(mode: Int, first: Int, count: Int, instances: Int) { calls += "draw $currentProgram vao $boundVertexArray" }
    override fun drawElements(mode: Int, count: Int, type: Int, offset: Long) { calls += "draw $currentProgram vao $boundVertexArray" }
    override fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Long, instances: Int) { calls += "draw $currentProgram vao $boundVertexArray" }

    override fun genQuery() = create("query")
    override fun deleteQuery(query: Int) = delete("query", query)
    override fun beginQuery(target: Int, query: Int) = use("query", query)
    override fun endQuery(target: Int) {}
    override fun getQueryObjectui(query: Int, pname: Int): Int { use("query", query); return if (pname == Gl.QUERY_RESULT) -1 else 1 }

    companion object {
        /** GL_INVALID_VALUE: the engine never reads it, so [Gles] does not declare it. */
        const val INVALID_VALUE = 0x0501
        private val CUBE_FACES = Gl.TEXTURE_CUBE_MAP_POSITIVE_X until Gl.TEXTURE_CUBE_MAP_POSITIVE_X + 6

        /** A driver that reads every cooked format. */
        val ALL_BLOCK_FORMATS = listOf(
            Gles.COMPRESSED_RGB8_ETC2, Gles.COMPRESSED_SRGB8_ETC2, Gles.COMPRESSED_RGBA8_ETC2_EAC, Gles.COMPRESSED_SRGB8_ALPHA8_ETC2_EAC,
            Gles.COMPRESSED_RGBA_ASTC_4x4, Gles.COMPRESSED_SRGB8_ALPHA8_ASTC_4x4,
        )
    }
}
