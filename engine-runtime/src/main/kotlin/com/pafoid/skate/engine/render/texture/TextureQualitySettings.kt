package com.pafoid.skate.engine.render.texture

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import java.util.WeakHashMap

/**
 * Any thread sets [level]; the rest is for the render thread. Image textures made by [createTexture] take the level at
 * once, and the renderer gives a new level to the loaded ones on its next frame ([applyChanges]).
 */
object TextureQualitySettings {
    @Volatile
    var level: TextureQualityLevel = TextureQualityLevel.HIGH

    private class Images {
        var level: TextureQualityLevel? = null

        /** The sampler each texture was made with, before the quality. */
        val samplers = WeakHashMap<RhiTexture, SamplerDesc>()
    }

    private val devices = WeakHashMap<RhiDevice, Images>()

    /** Free it with [close]. */
    fun createTexture(device: RhiDevice, desc: TextureDesc): RhiTexture {
        val texture = device.createTexture(desc.copy(sampler = sampler(desc.sampler, level, device.caps.maxAnisotropy)))
        if (followsQuality(desc.sampler)) devices.getOrPut(device) { Images() }.samplers[texture] = desc.sampler
        return texture
    }

    fun close(texture: RhiTexture) {
        devices.values.forEach { it.samplers.remove(texture) }
        texture.close()
    }

    fun applyChanges(device: RhiDevice) {
        val images = devices[device] ?: return
        val wanted = level
        if (images.level == wanted) return
        images.level = wanted
        for ((texture, authored) in images.samplers) {
            texture.setSampler(sampler(authored, wanted, device.caps.maxAnisotropy))
        }
    }

    /** Pixel art and textures without mipmaps keep their own filter. */
    private fun followsQuality(authored: SamplerDesc) = authored.minFilter == Filter.LINEAR_MIPMAP_LINEAR

    fun sampler(authored: SamplerDesc, level: TextureQualityLevel, hardwareMaxAnisotropy: Float): SamplerDesc {
        if (!followsQuality(authored)) return authored
        val anisotropy = level.maxAnisotropy.coerceAtMost(maxOf(1f, hardwareMaxAnisotropy))
        return authored.copy(minFilter = level.minFilter, anisotropy = anisotropy)
    }
}
