package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.render.ui.SdfGenerator
import java.io.File

/** Which characters a font's atlas holds: the Latin ranges, or printable ASCII only (a smaller atlas). */
enum class FontCharset(val chars: IntArray) {
    LATIN(SdfGenerator.LATIN),
    ASCII((32..126).toList().toIntArray()),
}

/**
 * Per-font import settings (GUI-22, from the EDT-106 audit), stored as `font.*` keys in the file's `.meta` sidecar (no
 * `AssetMeta` schema change, like the sound and texture settings). The defaults are what every font used before.
 */
data class FontImportSettings(
    /** Pixel size the glyphs are rasterized at; larger stays sharper when text is scaled up, at a bigger atlas. */
    val basePx: Int = DEFAULT_BASE_PX,
    /** Distance-field spread in texels: room for outlines and glows, at a bigger atlas. */
    val spread: Int = DEFAULT_SPREAD,
    /** Atlas width in texels; glyphs wrap into rows of this width. */
    val atlasWidth: Int = DEFAULT_ATLAS_WIDTH,
    val charset: FontCharset = FontCharset.LATIN,
) {
    /** Values outside their range are brought back in; an atlas width is the nearest allowed one. */
    fun sanitized(): FontImportSettings = copy(
        basePx = basePx.coerceIn(BASE_PX_RANGE),
        spread = spread.coerceIn(SPREAD_RANGE),
        atlasWidth = ATLAS_WIDTHS.minByOrNull { kotlin.math.abs(it - atlasWidth) } ?: DEFAULT_ATLAS_WIDTH,
    )

    /** The `font.*` sidecar keys (all of them, so the sidecar shows what is used). */
    fun toSettings(): Map<String, String> {
        val s = sanitized()
        return mapOf(
            BASE_PX to s.basePx.toString(),
            SPREAD to s.spread.toString(),
            ATLAS_WIDTH to s.atlasWidth.toString(),
            CHARSET to s.charset.name,
        )
    }

    /** [meta] with these settings written over its font keys; the GUID and other keys are kept. */
    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())

    companion object {
        const val BASE_PX = "font.basePx"
        const val SPREAD = "font.spread"
        const val ATLAS_WIDTH = "font.atlasWidth"
        const val CHARSET = "font.charset"

        const val DEFAULT_BASE_PX = 48
        const val DEFAULT_SPREAD = 8
        const val DEFAULT_ATLAS_WIDTH = 1024
        val BASE_PX_RANGE = 16..128
        val SPREAD_RANGE = 2..32
        val ATLAS_WIDTHS = listOf(256, 512, 1024, 2048, 4096)

        val EXTENSIONS = setOf("ttf", "otf")

        fun isFont(file: File): Boolean = file.extension.lowercase() in EXTENSIONS

        /** Missing or unreadable values fall back to the defaults. */
        fun from(settings: Map<String, String>) = FontImportSettings(
            basePx = settings[BASE_PX]?.toIntOrNull() ?: DEFAULT_BASE_PX,
            spread = settings[SPREAD]?.toIntOrNull() ?: DEFAULT_SPREAD,
            atlasWidth = settings[ATLAS_WIDTH]?.toIntOrNull() ?: DEFAULT_ATLAS_WIDTH,
            charset = FontCharset.entries.firstOrNull { it.name.equals(settings[CHARSET], ignoreCase = true) } ?: FontCharset.LATIN,
        ).sanitized()

        /** The settings in [font]'s sidecar; the defaults when it has none. */
        fun read(font: File): FontImportSettings = from(AssetMeta.read(font)?.settings.orEmpty())
    }
}
