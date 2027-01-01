package com.pafoid.skate.engine.render.texture

import com.pafoid.skate.engine.render.rhi.Filter

enum class TextureQualityLevel(
    /** For textures with smooth mipmaps. */
    val minFilter: Filter,
    /** Clamped to the hardware maximum. */
    val maxAnisotropy: Float,
) {
    LOW(Filter.NEAREST_MIPMAP_LINEAR, 1f),
    MEDIUM(Filter.LINEAR_MIPMAP_LINEAR, 4f),
    HIGH(Filter.LINEAR_MIPMAP_LINEAR, 16f);

    companion object {
        val DEFAULT = MEDIUM

        /** Unknown names give [DEFAULT]. */
        fun fromName(name: String?): TextureQualityLevel =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }
}
