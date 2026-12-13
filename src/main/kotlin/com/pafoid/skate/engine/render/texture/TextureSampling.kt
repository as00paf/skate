package com.pafoid.skate.engine.render.texture

enum class TextureQualityLevel(
    val minFilter: MinFilter,
    /** Clamped to the hardware maximum at runtime. */
    val defaultAnisotropy: Float,
    val generateMipmaps: Boolean = true,
) {
    LOW(MinFilter.NEAREST_MIPMAP_LINEAR, 1f),
    MEDIUM(MinFilter.LINEAR_MIPMAP_LINEAR, 4f),
    HIGH(MinFilter.LINEAR_MIPMAP_LINEAR, 16f);

    companion object {
        val DEFAULT = MEDIUM

        /** Unknown names give [DEFAULT]. */
        fun fromName(name: String?): TextureQualityLevel = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }

    val maxAnisotropy: Float get() = defaultAnisotropy
}

enum class MinFilter { LINEAR, NEAREST_MIPMAP_LINEAR, LINEAR_MIPMAP_LINEAR }

data class TextureSampling(val minFilter: MinFilter, val maxAnisotropy: Float, val generateMipmaps: Boolean) {
    companion object {
        /** [hardwareMaxAnisotropy] <= 1 means unsupported. */
        fun forQuality(level: TextureQualityLevel, hardwareMaxAnisotropy: Float): TextureSampling {
            val wanted = when (level) {
                TextureQualityLevel.LOW -> 1f
                TextureQualityLevel.MEDIUM -> 4f
                TextureQualityLevel.HIGH -> 16f
            }
            val aniso = wanted.coerceAtMost(maxOf(1f, hardwareMaxAnisotropy))
            val filter = if (level == TextureQualityLevel.LOW) MinFilter.NEAREST_MIPMAP_LINEAR else MinFilter.LINEAR_MIPMAP_LINEAR
            return TextureSampling(filter, aniso, generateMipmaps = true)
        }
    }
}
