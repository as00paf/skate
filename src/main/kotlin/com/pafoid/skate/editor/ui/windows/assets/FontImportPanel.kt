package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.ui.windows.assetBrowser.TextureThumbnail
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailPixels
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailScaler
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.FONT_ATLAS_WIDTHS
import com.pafoid.skate.engine.ui.FONT_BASE_PX_RANGE
import com.pafoid.skate.engine.ui.FONT_SPREAD_RANGE
import com.pafoid.skate.engine.ui.FontCharset
import com.pafoid.skate.engine.ui.FontImportSettings
import com.pafoid.skate.engine.ui.isFontFile
import com.pafoid.skate.engine.ui.readFontImportSettings
import imgui.ImGui
import imgui.type.ImInt
import org.lwjgl.system.MemoryUtil
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File

data class FontAtlasInfo(val width: Int, val height: Int, val glyphs: Int) {
    /** One byte per texel of the distance field (the GPU copy is RGBA, four times this). */
    val kilobytes: Int get() = (width.toLong() * height / 1024).toInt()

    companion object {
        fun of(file: File?, settings: FontImportSettings): FontAtlasInfo? = runCatching {
            val layout = SdfFont.estimate(file, settings)
            FontAtlasInfo(layout.atlasWidth, layout.atlasHeight, layout.glyphs.size)
        }.getOrNull()
    }
}

/**
 * The Properties window section for a selected font file: a sample of the text in the font, and its size,
 * distance-field spread, atlas width and charset.
 */
class FontImportPanel(
    strings: StringManager,
    /** Writes the settings (the editor runs the import settings operation); true when they were saved. */
    save: (File, FontImportSettings) -> Boolean,
) : ImportSettingsPanel<FontImportSettings>(
    strings, Icons.FILE_FONT, "btn.font_import", FontImportSettings(), ::readFontImportSettings, save, FontImportSettings::sanitized,
) {
    private var preview: TextureThumbnail? = null
    private var previewFor: File? = null
    private var info: FontAtlasInfo? = null
    private var infoFor: Pair<File, FontImportSettings>? = null

    /** Uploads the preview pixels; replaced in tests, which have no GL context. */
    internal var upload: (ThumbnailPixels) -> TextureThumbnail = ThumbnailScaler::upload

    override fun handles(file: File): Boolean = isFontFile(file)

    override fun rows(file: File, value: FontImportSettings): FontImportSettings {
        val thumb = previewTexture(file)
        if (thumb != null) {
            ImGui.image(thumb.texId, thumb.width.toFloat(), thumb.height.toFloat(), 0f, 0f, 1f, 1f)
        } else {
            MImGui.warningText("${Icons.INFO} ${s("lbl.font_import.unreadable")}")
        }
        ImGui.spacing()

        var v = value
        v = intRow("lbl.font_import.base_px", v.basePx, FONT_BASE_PX_RANGE) { v.copy(basePx = it) } ?: v
        v = intRow("lbl.font_import.spread", v.spread, FONT_SPREAD_RANGE) { v.copy(spread = it) } ?: v

        val widths = FONT_ATLAS_WIDTHS.map { it.toString() }.toTypedArray()
        val width = ImInt(FONT_ATLAS_WIDTHS.indexOf(v.sanitized().atlasWidth).coerceAtLeast(0))
        MImGui.propertyRow(s("lbl.font_import.atlas_width"), s("lbl.font_import.atlas_width.desc")) {
            if (ImGui.combo("##font_atlas_width", width, widths, widths.size)) v = v.copy(atlasWidth = FONT_ATLAS_WIDTHS[width.get()])
        }

        v = enumRow("lbl.font_import.charset", FontCharset.entries, v.charset) { v.copy(charset = it) } ?: v
        atlasInfo(file, v)?.let { MImGui.textDisabled(strings.getString("lbl.font_import.atlas_info", it.width, it.height, it.glyphs, it.kilobytes)) }
        return v
    }

    internal fun atlasInfo(file: File, settings: FontImportSettings): FontAtlasInfo? {
        val key = file to settings.sanitized()
        if (key != infoFor) {
            infoFor = key
            info = FontAtlasInfo.of(file, key.second)
        }
        return info
    }

    private fun previewTexture(file: File): TextureThumbnail? {
        if (file != previewFor) {
            preview?.texture?.close()
            previewFor = file
            preview = renderSample(file, s("lbl.font_import.sample"))?.let(upload)
        }
        return preview
    }

    private fun intRow(key: String, value: Int, range: IntRange, change: (Int) -> FontImportSettings): FontImportSettings? {
        var result: FontImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            val a = intArrayOf(value)
            if (ImGui.dragInt("##$key", a, 0.5f, range.first, range.last)) result = change(a[0].coerceIn(range))
        }
        return result
    }
}

private const val SAMPLE_PX = 28f
private const val WIDTH = 360
private const val HEIGHT = 96

private fun renderSample(file: File, sample: String): ThumbnailPixels? = runCatching {
    System.setProperty("java.awt.headless", "true")
    val font = Font.createFont(Font.TRUETYPE_FONT, file).deriveFont(SAMPLE_PX)
    val image = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    g.font = font
    g.color = Color.WHITE
    val lineHeight = g.fontMetrics.height
    sample.lines().take(HEIGHT / lineHeight).forEachIndexed { i, line ->
        g.drawString(line, 4f, 4f + g.fontMetrics.ascent + i * lineHeight)
    }
    g.dispose()
    val pixels = MemoryUtil.memAlloc(WIDTH * HEIGHT * 4)
    for (argb in image.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH)) {
        pixels.put((argb shr 16).toByte()).put((argb shr 8).toByte()).put(argb.toByte()).put((argb ushr 24).toByte())
    }
    pixels.flip()
    ThumbnailPixels(WIDTH, HEIGHT, WIDTH, HEIGHT, pixels)
}.getOrNull()
