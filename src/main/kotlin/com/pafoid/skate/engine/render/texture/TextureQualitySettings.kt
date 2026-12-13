package com.pafoid.skate.engine.render.texture

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.assets.data.Texture

/** Main thread only. */
object TextureQualitySettings {
    @Volatile
    var level: TextureQualityLevel = TextureQualityLevel.HIGH

    fun sampling(): TextureSampling {
        val l = level
        return TextureSampling(l.minFilter, l.maxAnisotropy, l.generateMipmaps)
    }

    fun apply(newLevel: TextureQualityLevel, textures: Collection<Texture>) {
        level = newLevel
        textures.forEach { texture -> texture.rhi?.let(::applyTo) }
    }

    fun applyTo(texture: RhiTexture) {
        val s = sampling()
        val filter = when (s.minFilter) {
            MinFilter.LINEAR -> Filter.LINEAR
            MinFilter.NEAREST_MIPMAP_LINEAR -> Filter.NEAREST_MIPMAP_LINEAR
            MinFilter.LINEAR_MIPMAP_LINEAR -> Filter.LINEAR_MIPMAP_LINEAR
        }
        texture.setSampler(texture.sampler.copy(minFilter = filter, anisotropy = s.maxAnisotropy))
    }
}
