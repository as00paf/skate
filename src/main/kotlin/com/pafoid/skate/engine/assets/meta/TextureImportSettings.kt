package com.pafoid.skate.engine.assets.meta

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import java.io.File

enum class TextureFilter { POINT, LINEAR }

enum class TextureWrap { REPEAT, CLAMP }

enum class TextureCompression { NONE, COMPRESSED }

/** Stored as `texture.*` keys in the `.meta` sidecar (no schema change). */
data class TextureImportSettings(
    /** Off for data (normal, roughness maps). */
    val srgb: Boolean = false,
    val filter: TextureFilter = TextureFilter.LINEAR,
    val mipmaps: Boolean = true,
    val wrap: TextureWrap = TextureWrap.REPEAT,
    val compression: TextureCompression = TextureCompression.NONE,
) {
    /** The minification filter uses mipmaps only when there are some. */
    fun sampler(): SamplerDesc {
        val min = when (filter) {
            TextureFilter.POINT -> if (mipmaps) Filter.NEAREST_MIPMAP_LINEAR else Filter.NEAREST
            TextureFilter.LINEAR -> if (mipmaps) Filter.LINEAR_MIPMAP_LINEAR else Filter.LINEAR
        }
        val mag = if (filter == TextureFilter.POINT) Filter.NEAREST else Filter.LINEAR
        return SamplerDesc(minFilter = min, magFilter = mag, wrap = if (wrap == TextureWrap.CLAMP) Wrap.CLAMP_TO_EDGE else Wrap.REPEAT)
    }

    /** 1 without mipmaps. */
    fun mipLevels(width: Int, height: Int): Int = if (mipmaps) TextureDesc.fullMipChain(width, height) else 1

    fun toSettings(): Map<String, String> = mapOf(
        SRGB to srgb.toString(),
        FILTER to filter.name,
        MIPMAPS to mipmaps.toString(),
        WRAP to wrap.name,
        COMPRESSION to compression.name,
    )

    /** Only what changes `TextureCooker` output; filter, wrap and compression are sampler or load-time choices. */
    fun cookingSettings(): Map<String, String> = mapOf(SRGB to srgb.toString(), MIPMAPS to mipmaps.toString())

    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())

    companion object {
        const val PREFIX = "texture."
        const val SRGB = "texture.srgb"
        const val FILTER = "texture.filter"
        const val MIPMAPS = "texture.mipmaps"
        const val WRAP = "texture.wrap"
        const val COMPRESSION = "texture.compression"

        val EXTENSIONS = setOf("png", "jpg", "jpeg", "tga", "bmp", "psd", "gif", "hdr", "pic", "pnm")

        fun isTexture(file: File): Boolean = file.extension.lowercase() in EXTENSIONS

        /** Missing or unreadable values fall back to the defaults. */
        fun from(settings: Map<String, String>) = TextureImportSettings(
            srgb = settings[SRGB]?.toBooleanStrictOrNull() ?: false,
            filter = enumOf<TextureFilter>(settings[FILTER]) ?: TextureFilter.LINEAR,
            mipmaps = settings[MIPMAPS]?.toBooleanStrictOrNull() ?: true,
            wrap = enumOf<TextureWrap>(settings[WRAP]) ?: TextureWrap.REPEAT,
            compression = enumOf<TextureCompression>(settings[COMPRESSION]) ?: TextureCompression.NONE,
        )

        fun read(texture: File): TextureImportSettings = from(AssetMeta.read(texture)?.settings.orEmpty())

        /** The defaults for in-memory images (no path). */
        fun forPath(path: String?): TextureImportSettings = if (path.isNullOrBlank()) TextureImportSettings() else read(File(path))

        private inline fun <reified E : Enum<E>> enumOf(value: String?): E? =
            value?.let { v -> enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } }
    }
}
