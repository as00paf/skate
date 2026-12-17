package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.BlockCompression
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import org.lwjgl.opengl.EXTTextureCompressionS3TC.GL_COMPRESSED_RGBA_S3TC_DXT5_EXT
import org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT
import org.lwjgl.opengl.EXTTextureSRGB.GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT
import org.lwjgl.opengl.GL11.GL_NONE
import org.lwjgl.opengl.GL11.GL_TEXTURE_2D
import org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER
import org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER
import org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_S
import org.lwjgl.opengl.GL11.GL_TEXTURE_WRAP_T
import org.lwjgl.opengl.GL11.GL_UNPACK_ALIGNMENT
import org.lwjgl.opengl.GL11.glBindTexture
import org.lwjgl.opengl.GL11.glDeleteTextures
import org.lwjgl.opengl.GL11.glGenTextures
import org.lwjgl.opengl.GL11.glPixelStorei
import org.lwjgl.opengl.GL11.glTexImage2D
import org.lwjgl.opengl.GL11.glTexParameterf
import org.lwjgl.opengl.GL11.glTexParameteri
import org.lwjgl.opengl.GL11.glTexSubImage2D
import org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL
import org.lwjgl.opengl.GL12.GL_TEXTURE_WRAP_R
import org.lwjgl.opengl.GL12.glTexImage3D
import org.lwjgl.opengl.GL12.glTexSubImage3D
import org.lwjgl.opengl.GL13.GL_TEXTURE_CUBE_MAP_POSITIVE_X
import org.lwjgl.opengl.GL13.glCompressedTexImage2D
import org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_FUNC
import org.lwjgl.opengl.GL14.GL_TEXTURE_COMPARE_MODE
import org.lwjgl.opengl.GL30.GL_COMPARE_REF_TO_TEXTURE
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import org.lwjgl.opengl.GL30.glGenerateMipmap
import org.lwjgl.system.MemoryUtil
import java.lang.ref.Reference
import java.nio.ByteBuffer

/**
 * Every call binds with raw GL, then invalidates [GLBindings] so the cache never skips a later bind. With
 * [blockCompression] a COMPRESSED texture stores CPU-encoded BC3 blocks.
 */
internal class GlTexture(
    override val desc: TextureDesc,
    private val anisotropyAvailable: Boolean,
    blockCompression: Boolean = false,
) : RhiTexture {
    override val isBlockCompressed: Boolean = blockCompression && desc.format.isCompressed && desc.type == TextureType.TEXTURE_2D

    /** Kept to build the compressed mip chain. */
    private var level0: ByteArray? = null
    val id: Int = glGenTextures()
    private val target = GlFormats.textureTarget(desc.type)
    private val layersAllocated = BooleanArray(desc.mipLevels)

    /** Level 0 of a 2D texture has storage: a region upload before any [upload] allocates it first. */
    private var level0Allocated = false
    private var closed = false

    override var sampler: SamplerDesc = desc.sampler
        private set

    override val nativeHandle: Long get() = id.toLong()

    init {
        withBound {
            // A chain shorter than the full one is otherwise mipmap-incomplete and samples black
            glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, desc.mipLevels - 1)
            applySampler(desc.sampler, previous = null)
        }
    }

    private inline fun withBound(block: () -> Unit) {
        glBindTexture(target, id)
        block()
        GLBindings.cache.invalidate()
    }

    override fun upload(level: Int, layer: Int, data: ByteBuffer?) {
        require(level in 0 until desc.mipLevels) { "Level $level outside 0..${desc.mipLevels - 1}" }
        require(layer in 0 until desc.layers) { "Layer $layer outside 0..${desc.layers - 1}" }
        val w = maxOf(1, desc.width shr level)
        val h = maxOf(1, desc.height shr level)
        if (isBlockCompressed) return uploadCompressed(level, w, h, data)
        val (internal, format, type) = GlFormats.texture(desc.format)
        withBound {
            when (desc.type) {
                TextureType.TEXTURE_2D -> {
                    glTexImage2D(GL_TEXTURE_2D, level, internal, w, h, 0, format, type, data)
                    if (level == 0) level0Allocated = true
                }
                TextureType.CUBE -> glTexImage2D(GL_TEXTURE_CUBE_MAP_POSITIVE_X + layer, level, internal, w, h, 0, format, type, data)
                TextureType.TEXTURE_2D_ARRAY -> {
                    if (!layersAllocated[level]) {
                        glTexImage3D(GL_TEXTURE_2D_ARRAY, level, internal, w, h, desc.layers, 0, format, type, null as ByteBuffer?)
                        layersAllocated[level] = true
                    }
                    if (data != null) glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, layer, w, h, 1, format, type, data)
                }
            }
        }
        // LWJGL passes only the address: a caller dropping its last reference let a GC free the pixels before the
        // driver copied them (access violation in glTexImage2D)
        Reference.reachabilityFence(data)
    }

    override fun uploadRegion(x: Int, y: Int, width: Int, height: Int, data: ByteBuffer) {
        require(desc.type == TextureType.TEXTURE_2D && !isBlockCompressed) { "Region uploads need an uncompressed 2D texture: $desc" }
        require(x >= 0 && y >= 0 && x + width <= desc.width && y + height <= desc.height) { "Region $x,$y ${width}x$height outside $desc" }
        if (width <= 0 || height <= 0) return
        val (internal, format, type) = GlFormats.texture(desc.format)
        withBound {
            // createTexture allocates no storage, and a sub-image upload into none is an error GL drops silently
            if (!level0Allocated) {
                glTexImage2D(GL_TEXTURE_2D, 0, internal, desc.width, desc.height, 0, format, type, null as ByteBuffer?)
                level0Allocated = true
            }
            // Rows of R8 regions are not 4-byte aligned
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
            glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height, format, type, data)
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4)
        }
        Reference.reachabilityFence(data)
    }

    private fun uploadCompressed(level: Int, w: Int, h: Int, data: ByteBuffer?) {
        val rgba = ByteArray(w * h * 4).also { data?.duplicate()?.get(it) }
        if (level == 0) level0 = rgba
        val blocks = BlockCompression.encode(rgba, w, h)
        val buffer = MemoryUtil.memAlloc(blocks.size)
        try {
            buffer.put(blocks).flip()
            val internal = if (desc.format.isSrgb) GL_COMPRESSED_SRGB_ALPHA_S3TC_DXT5_EXT else GL_COMPRESSED_RGBA_S3TC_DXT5_EXT
            withBound { glCompressedTexImage2D(GL_TEXTURE_2D, level, internal, w, h, 0, buffer) }
        } finally {
            MemoryUtil.memFree(buffer)
        }
    }

    override fun generateMips() {
        if (!isBlockCompressed) return withBound { glGenerateMipmap(target) }
        var rgba = level0 ?: return
        var w = desc.width
        var h = desc.height
        for (level in 1 until desc.mipLevels) {
            rgba = BlockCompression.downsample(rgba, w, h, desc.format.isSrgb)
            w = maxOf(1, w / 2)
            h = maxOf(1, h / 2)
            uploadCompressed(level, w, h, ByteBuffer.wrap(rgba))
        }
    }

    override fun setSampler(sampler: SamplerDesc) {
        val previous = this.sampler
        if (previous == sampler) return
        withBound { applySampler(sampler, previous) }
    }

    /** All of them, except a default anisotropy, when [previous] is null. */
    private fun applySampler(s: SamplerDesc, previous: SamplerDesc?) {
        if (previous?.wrap != s.wrap) {
            val wrap = GlFormats.wrap(s.wrap)
            glTexParameteri(target, GL_TEXTURE_WRAP_S, wrap)
            if (desc.type != TextureType.TEXTURE_2D) glTexParameteri(target, GL_TEXTURE_WRAP_R, wrap)
        }
        if (previous?.wrapV != s.wrapV) glTexParameteri(target, GL_TEXTURE_WRAP_T, GlFormats.wrap(s.wrapV))
        if (previous?.minFilter != s.minFilter) glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GlFormats.filter(s.minFilter))
        if (previous?.magFilter != s.magFilter) glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GlFormats.filter(s.magFilter))
        if (anisotropyAvailable && (previous?.anisotropy ?: 1f) != s.anisotropy) {
            glTexParameterf(target, GL_TEXTURE_MAX_ANISOTROPY_EXT, s.anisotropy)
        }
        if (previous?.compare != s.compare) {
            val compare = s.compare
            if (compare != null) {
                glTexParameteri(target, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE)
                glTexParameteri(target, GL_TEXTURE_COMPARE_FUNC, GlFormats.compare(compare))
            } else if (previous != null) {
                glTexParameteri(target, GL_TEXTURE_COMPARE_MODE, GL_NONE)
            }
        }
        this.sampler = s
    }

    override fun close() {
        if (closed) return
        closed = true
        glDeleteTextures(id)
    }
}
