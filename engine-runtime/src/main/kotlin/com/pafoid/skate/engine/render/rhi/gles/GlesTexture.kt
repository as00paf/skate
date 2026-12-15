package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import java.nio.ByteBuffer

/**
 * Every call binds on the active unit, then invalidates the binding cache so a later bind of the previous texture is
 * not skipped. With [retainContents], uploads stay on the CPU for [restore]; attachments retain nothing.
 */
internal class GlesTexture(
    private val device: GlesDevice,
    override val desc: TextureDesc,
    private val retainContents: Boolean,
    attachment: Boolean = false,
) : RhiTexture, GlesObject {
    private val api get() = device.api
    var id: Int = api.genTexture()
        private set
    private val target = GlesFormats.textureTarget(desc.type)
    private val format = GlesFormats.texture(desc.format, attachment, device.features)

    /** What GL stores: for a float attachment, the format the device can render to. */
    val internalFormat: Int get() = format.internal
    private val blockFormat = desc.blocks?.let { GlesFormats.blocks(it, desc.format.isSrgb) }

    private val allocated = BooleanArray(desc.mipLevels)

    private val contents = Array(desc.mipLevels) { arrayOfNulls<ByteArray>(desc.layers) }

    /** Per level: built by [generateMips] since its last upload. */
    private val generated = BooleanArray(desc.mipLevels)
    private var closed = false

    var owner: GlesRenderTarget? = null

    override var sampler: SamplerDesc = desc.sampler
        private set

    override val nativeHandle: Long get() = id.toLong()

    init {
        if (attachment) GlesFormats.fallbackLoss(desc.format, format.internal)?.let {
            device.warnOnce("${desc.format} target $it: this GL ES 3.0 device renders to no wider float format")
        }
        configure()
    }

    override fun upload(level: Int, layer: Int, data: ByteBuffer?) {
        require(desc.blocks == null) { "A ${desc.blocks} texture takes uploadBlocks: $desc" }
        require(level in 0 until desc.mipLevels) { "Level $level outside 0..${desc.mipLevels - 1}" }
        require(layer in 0 until desc.layers) { "Layer $layer outside 0..${desc.layers - 1}" }
        if (retainContents) {
            contents[level][layer] = data?.let { d -> ByteArray(d.remaining()).also { d.duplicate().get(it) } }
            generated[level] = false
        }
        withBound { specify(level, layer, data?.let(::direct)) }
    }

    override fun uploadBlocks(level: Int, data: ByteBuffer) {
        val blocks = requireNotNull(desc.blocks) { "Not a block texture: $desc" }
        require(level in 0 until desc.mipLevels) { "Level $level outside 0..${desc.mipLevels - 1}" }
        val size = blocks.size(levelWidth(level), levelHeight(level))
        require(data.remaining() == size) { "Level $level of $desc needs $size bytes of $blocks, got ${data.remaining()}" }
        if (retainContents) contents[level][0] = ByteArray(size).also { data.duplicate().get(it) }
        withBound { specifyBlocks(level, direct(data)) }
    }

    override fun uploadRegion(x: Int, y: Int, width: Int, height: Int, data: ByteBuffer) {
        require(desc.type == TextureType.TEXTURE_2D && desc.blocks == null) { "Region uploads need an uncompressed 2D texture: $desc" }
        require(x >= 0 && y >= 0 && x + width <= desc.width && y + height <= desc.height) { "Region $x,$y ${width}x$height outside $desc" }
        if (width <= 0 || height <= 0) return
        if (retainContents) patchLevel0(x, y, width, height, data)
        withBound {
            // createTexture allocates no storage, and a sub-image upload into none is an error GL drops silently
            if (!allocated[0]) specify(0, 0, null)
            // Rows of R8 regions are not 4-byte aligned
            api.pixelStorei(Gles.UNPACK_ALIGNMENT, 1)
            api.texSubImage2D(Gles.TEXTURE_2D, 0, x, y, width, height, format.format, format.type, direct(data))
            api.pixelStorei(Gles.UNPACK_ALIGNMENT, 4)
        }
    }

    override fun generateMips() {
        require(desc.blocks == null) { "GL ES builds no mips of ${desc.blocks} blocks: upload every level" }
        for (level in 1 until desc.mipLevels) {
            generated[level] = true
            contents[level].fill(null)
            allocated[level] = true
        }
        withBound { api.generateMipmap(target) }
    }

    override fun setSampler(sampler: SamplerDesc) {
        val previous = this.sampler
        if (previous == sampler) return
        withBound { applySampler(sampler, previous) }
    }

    override fun lose() {
        id = 0
    }

    override fun restore() {
        id = api.genTexture()
        configure()
        withBound {
            respecify(0)
            // Generating overwrites every level above 0, so levels uploaded after the last generation come after it
            if (generated.any { it }) api.generateMipmap(target)
            for (level in 1 until desc.mipLevels) if (!generated[level]) respecify(level)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (!device.isContextLost) api.deleteTexture(id)
        contents.forEach { it.fill(null) }
    }

    private fun configure() = withBound {
        // Only the declared levels exist: a shorter chain than the full one is otherwise mipmap-incomplete
        api.texParameteri(target, Gles.TEXTURE_MAX_LEVEL, desc.mipLevels - 1)
        applySampler(sampler, previous = null)
    }

    private fun respecify(level: Int) {
        if (!allocated[level]) return
        if (blockFormat != null) {
            contents[level][0]?.let { specifyBlocks(level, staged(it)) }
            return
        }
        for (layer in 0 until desc.layers) specify(level, layer, contents[level][layer]?.let(::staged), restoring = true)
    }

    /** Needs the texture bound. */
    private fun specifyBlocks(level: Int, data: ByteBuffer) {
        api.compressedTexImage2D(Gles.TEXTURE_2D, level, blockFormat!!, levelWidth(level), levelHeight(level), data)
        allocated[level] = true
    }

    private fun levelWidth(level: Int) = maxOf(1, desc.width shr level)

    private fun levelHeight(level: Int) = maxOf(1, desc.height shr level)

    /** Needs the texture bound; null [data] allocates storage only. */
    private fun specify(level: Int, layer: Int, data: ByteBuffer?, restoring: Boolean = false) {
        val w = levelWidth(level)
        val h = levelHeight(level)
        when (desc.type) {
            TextureType.TEXTURE_2D -> api.texImage2D(Gles.TEXTURE_2D, level, format.internal, w, h, format.format, format.type, data)
            TextureType.CUBE ->
                api.texImage2D(Gles.TEXTURE_CUBE_MAP_POSITIVE_X + layer, level, format.internal, w, h, format.format, format.type, data)
            TextureType.TEXTURE_2D_ARRAY -> {
                if (!allocated[level] || (restoring && layer == 0)) {
                    api.texImage3D(Gles.TEXTURE_2D_ARRAY, level, format.internal, w, h, desc.layers, format.format, format.type, null)
                }
                if (data != null) api.texSubImage3D(Gles.TEXTURE_2D_ARRAY, level, 0, 0, layer, w, h, 1, format.format, format.type, data)
            }
        }
        allocated[level] = true
    }

    /**
     * Writes a tightly packed region into the retained level 0, which keeps the layout of a full upload: rows padded
     * to GL's default unpack alignment of 4 bytes (an R8 texture of odd width otherwise comes back skewed).
     */
    private fun patchLevel0(x: Int, y: Int, width: Int, height: Int, data: ByteBuffer) {
        val bpp = desc.format.bytesPerPixel
        val stride = (desc.width * bpp + UNPACK_ALIGNMENT - 1) / UNPACK_ALIGNMENT * UNPACK_ALIGNMENT
        val level0 = contents[0][0] ?: ByteArray(stride * desc.height).also { contents[0][0] = it }
        val row = width * bpp
        for (r in 0 until height) data.get(data.position() + r * row, level0, (y + r) * stride + x * bpp, row)
    }

    /** Sets the parameters that differ from [previous] (all of them, except a default anisotropy, when null). */
    private fun applySampler(s: SamplerDesc, previous: SamplerDesc?) {
        val compare = s.compare != null
        val floatLinear = device.features.floatLinear
        if (previous?.wrap != s.wrap) {
            val wrap = GlesFormats.wrap(s.wrap)
            api.texParameteri(target, Gles.TEXTURE_WRAP_S, wrap)
            if (desc.type != TextureType.TEXTURE_2D) api.texParameteri(target, Gles.TEXTURE_WRAP_R, wrap)
        }
        if (previous?.wrapV != s.wrapV) api.texParameteri(target, Gles.TEXTURE_WRAP_T, GlesFormats.wrap(s.wrapV))
        val compareChanged = (previous?.compare != null) != compare
        if (previous?.minFilter != s.minFilter || compareChanged) {
            api.texParameteri(target, Gles.TEXTURE_MIN_FILTER, GlesFormats.filter(s.minFilter, desc.format, compare, floatLinear))
        }
        if (previous?.magFilter != s.magFilter || compareChanged) {
            api.texParameteri(target, Gles.TEXTURE_MAG_FILTER, GlesFormats.filter(s.magFilter, desc.format, compare, floatLinear))
        }
        if (device.features.anisotropy && (previous?.anisotropy ?: 1f) != s.anisotropy) {
            api.texParameterf(target, Gles.TEXTURE_MAX_ANISOTROPY_EXT, s.anisotropy)
        }
        if (previous?.compare != s.compare) {
            val func = s.compare
            if (func != null) {
                api.texParameteri(target, Gles.TEXTURE_COMPARE_MODE, Gles.COMPARE_REF_TO_TEXTURE)
                api.texParameteri(target, Gles.TEXTURE_COMPARE_FUNC, GlesFormats.compare(func))
            } else if (previous != null) {
                api.texParameteri(target, Gles.TEXTURE_COMPARE_MODE, Gles.NONE)
            }
        }
        sampler = s
    }

    private inline fun withBound(block: () -> Unit) {
        api.bindTexture(target, id)
        block()
        device.bindings.invalidate()
    }

    /** The LWJGL binding reads only direct buffers. */
    private fun direct(data: ByteBuffer): ByteBuffer = if (data.isDirect) data else staged(data)

    private fun staged(data: ByteBuffer): ByteBuffer =
        if (api.readsHeapBuffers) data.duplicate()
        else device.staging.take(data.remaining()).also { it.put(data.duplicate()).flip() }

    private fun staged(bytes: ByteArray): ByteBuffer =
        if (api.readsHeapBuffers) ByteBuffer.wrap(bytes)
        else device.staging.take(bytes.size).also { it.put(bytes).flip() }

    private companion object {
        /** GL's default `GL_UNPACK_ALIGNMENT`, which full uploads use. */
        const val UNPACK_ALIGNMENT = 4
    }
}
