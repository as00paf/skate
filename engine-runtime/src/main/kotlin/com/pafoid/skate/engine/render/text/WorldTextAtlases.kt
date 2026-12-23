package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.ui.SdfFontData
import java.nio.ByteBuffer
import java.util.IdentityHashMap

/** One distance texture with mipmaps per font the scene has drawn text in. */
internal class WorldTextAtlases(private val device: () -> RhiDevice) {
    private val textures = IdentityHashMap<SdfFontData, RhiTexture>()

    fun of(font: SdfFontData): RhiTexture = textures[font] ?: upload(font).also { textures[font] = it }

    private fun upload(font: SdfFontData): RhiTexture {
        val rhi = device()
        val texture = rhi.createTexture(TextureDesc(
            TextureType.TEXTURE_2D, PixelFormat.R8, font.width, font.height,
            mipLevels = minOf(MIP_LEVELS, TextureDesc.fullMipChain(font.width, font.height)),
            sampler = SamplerDesc(
                minFilter = Filter.LINEAR_MIPMAP_LINEAR, magFilter = Filter.LINEAR, wrap = Wrap.CLAMP_TO_EDGE,
                anisotropy = rhi.caps.maxAnisotropy.coerceIn(1f, MAX_ANISOTROPY),
            ),
        ))
        val texels = ByteBuffer.allocateDirect(font.distances.size).put(font.distances).flip()
        texture.uploadRegion(0, 0, font.width, font.height, texels)
        texture.generateMips()
        return texture
    }

    fun destroy() {
        textures.values.forEach { it.close() }
        textures.clear()
    }

    private companion object {
        /** Beyond the fourth level the padding between glyphs is under a texel and neighbours bleed into each other. */
        const val MIP_LEVELS = 4

        /** Keeps text on the floor sharp along the view. */
        const val MAX_ANISOTROPY = 4f
    }
}
