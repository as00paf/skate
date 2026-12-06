package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.render.ui.SdfGenerator
import java.io.File
import kotlin.math.abs

private const val BASE_PX_KEY = "font.basePx"
private const val SPREAD_KEY = "font.spread"
private const val ATLAS_WIDTH_KEY = "font.atlasWidth"
private const val CHARSET_KEY = "font.charset"

private const val DEFAULT_BASE_PX = 48
private const val DEFAULT_SPREAD = 8
private const val DEFAULT_ATLAS_WIDTH = 1024

val FONT_BASE_PX_RANGE = 16..128
val FONT_SPREAD_RANGE = 2..32
val FONT_ATLAS_WIDTHS = listOf(256, 512, 1024, 2048, 4096)

private val FONT_EXTENSIONS = setOf("ttf", "otf")

/** Which characters a font's atlas holds: the Latin ranges, or printable ASCII only (a smaller atlas). */
enum class FontCharset(val chars: IntArray) {
    LATIN(SdfGenerator.LATIN),
    ASCII((32..126).toList().toIntArray()),
}

/**
 * Per-font import settings, stored as `font.*` keys in the file's `.meta` sidecar (no `AssetMeta` schema change, like
 * the sound and texture settings). The defaults are what every font used before.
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
        basePx = basePx.coerceIn(FONT_BASE_PX_RANGE),
        spread = spread.coerceIn(FONT_SPREAD_RANGE),
        atlasWidth = FONT_ATLAS_WIDTHS.minByOrNull { abs(it - atlasWidth) } ?: DEFAULT_ATLAS_WIDTH,
    )

    /** All the `font.*` sidecar keys, so the sidecar shows what is used. */
    fun toSettings(): Map<String, String> {
        val s = sanitized()
        return mapOf(
            BASE_PX_KEY to s.basePx.toString(),
            SPREAD_KEY to s.spread.toString(),
            ATLAS_WIDTH_KEY to s.atlasWidth.toString(),
            CHARSET_KEY to s.charset.name,
        )
    }

    /** [meta] with these settings written over its font keys; the GUID and other keys are kept. */
    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())
}

fun isFontFile(file: File): Boolean = file.extension.lowercase() in FONT_EXTENSIONS

/** Missing or unreadable values fall back to the defaults. */
fun fontImportSettingsFrom(settings: Map<String, String>) = FontImportSettings(
    basePx = settings[BASE_PX_KEY]?.toIntOrNull() ?: DEFAULT_BASE_PX,
    spread = settings[SPREAD_KEY]?.toIntOrNull() ?: DEFAULT_SPREAD,
    atlasWidth = settings[ATLAS_WIDTH_KEY]?.toIntOrNull() ?: DEFAULT_ATLAS_WIDTH,
    charset = FontCharset.entries.firstOrNull { it.name.equals(settings[CHARSET_KEY], ignoreCase = true) } ?: FontCharset.LATIN,
).sanitized()

/** The settings in [font]'s sidecar; the defaults when it has none. */
fun readFontImportSettings(font: File): FontImportSettings = fontImportSettingsFrom(AssetMeta.read(font)?.settings.orEmpty())
