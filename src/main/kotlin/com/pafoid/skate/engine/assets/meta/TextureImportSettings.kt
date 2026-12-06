package com.pafoid.skate.engine.assets.meta

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import java.io.File

/** How a texture is sampled between texels: blocky (pixel art, UI) or smooth. */
enum class TextureFilter { POINT, LINEAR }

/** What a texture does past its edges: tile, or stretch the edge texels (decals, UI, skies). */
enum class TextureWrap { REPEAT, CLAMP }

/** GPU compression of a texture's pixels: less video memory for some quality. */
enum class TextureCompression { NONE, COMPRESSED }

/**
 * Per-texture import settings (AST-45, from the EDT-106 audit), stored as `texture.*` keys in the file's `.meta`
 * sidecar (no `AssetMeta` schema change, like the sound settings). The defaults are what every texture used before.
 */
data class TextureImportSettings(
    /** The pixels are sRGB colour (albedo, UI), decoded to linear when sampled; off for data (normal, roughness maps). */
    val srgb: Boolean = false,
    val filter: TextureFilter = TextureFilter.LINEAR,
    /** Smaller copies for distant surfaces: less shimmering, a third more memory. */
    val mipmaps: Boolean = true,
    val wrap: TextureWrap = TextureWrap.REPEAT,
    val compression: TextureCompression = TextureCompression.NONE,
) {
    /** The sampler these settings give: the minification filter uses the mipmaps only when there are some. */
    fun sampler(): SamplerDesc {
        val min = when (filter) {
            TextureFilter.POINT -> if (mipmaps) Filter.NEAREST_MIPMAP_LINEAR else Filter.NEAREST
            TextureFilter.LINEAR -> if (mipmaps) Filter.LINEAR_MIPMAP_LINEAR else Filter.LINEAR
        }
        val mag = if (filter == TextureFilter.POINT) Filter.NEAREST else Filter.LINEAR
        return SamplerDesc(minFilter = min, magFilter = mag, wrap = if (wrap == TextureWrap.CLAMP) Wrap.CLAMP_TO_EDGE else Wrap.REPEAT)
    }

    /** Mip levels of a [width] x [height] texture: the full chain, or 1 without mipmaps. */
    fun mipLevels(width: Int, height: Int): Int = if (mipmaps) TextureDesc.fullMipChain(width, height) else 1

    /** The `texture.*` sidecar keys (all of them, so the sidecar shows what is used). */
    fun toSettings(): Map<String, String> = mapOf(
        SRGB to srgb.toString(),
        FILTER to filter.name,
        MIPMAPS to mipmaps.toString(),
        WRAP to wrap.name,
        COMPRESSION to compression.name,
    )

    /** [meta] with these settings written over its texture keys; the GUID and other keys are kept. */
    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())

    companion object {
        const val PREFIX = "texture."
        const val SRGB = "texture.srgb"
        const val FILTER = "texture.filter"
        const val MIPMAPS = "texture.mipmaps"
        const val WRAP = "texture.wrap"
        const val COMPRESSION = "texture.compression"

        /** Image files the texture loader decodes (stb). */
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

        /** The settings in [texture]'s sidecar; the defaults when it has none. */
        fun read(texture: File): TextureImportSettings = from(AssetMeta.read(texture)?.settings.orEmpty())

        /** [read] for a decoded file path; the defaults for in-memory images (no path). */
        fun forPath(path: String?): TextureImportSettings = if (path.isNullOrBlank()) TextureImportSettings() else read(File(path))

        private inline fun <reified E : Enum<E>> enumOf(value: String?): E? =
            value?.let { v -> enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } }
    }
}
