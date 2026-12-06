package com.pafoid.skate.editor.ui.windows

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.SaveFontImportSettingsCommand
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailPixels
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailScaler
import com.pafoid.skate.editor.ui.windows.assetBrowser.TextureThumbnail
import com.pafoid.skate.engine.assets.AssetMeta
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.FontCharset
import com.pafoid.skate.engine.ui.FontImportSettings
import imgui.ImGui
import imgui.type.ImInt
import org.lwjgl.system.MemoryUtil
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import com.pafoid.skate.engine.ui.FONT_ATLAS_WIDTHS
import com.pafoid.skate.engine.ui.FONT_BASE_PX_RANGE
import com.pafoid.skate.engine.ui.FONT_SPREAD_RANGE
import com.pafoid.skate.engine.ui.isFontFile
import com.pafoid.skate.engine.ui.readFontImportSettings

/**
 * Edits of one font's import settings until Apply or Revert (GUI-22). Reloads the stored value when another file is
 * shown, or when the sidecar changes on disk while nothing is being edited. Pure.
 */
class FontSettingsDraft {
    var file: File? = null
        private set
    var saved = FontImportSettings()
        private set
    var value = FontImportSettings()

    val dirty: Boolean get() = value != saved

    fun show(file: File, stored: FontImportSettings) {
        if (file != this.file || !dirty) {
            this.file = file
            saved = stored
            value = stored
        }
    }

    fun revert() {
        value = saved
    }

    fun applied() {
        saved = value
    }
}

/** Size of a font's SDF atlas under some settings, for the panel's read-out. */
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
 * The Properties window section for a selected font file (GUI-22, from the EDT-106 audit): a sample of the text in the
 * font, and its size, distance-field spread, atlas width and charset. Apply runs the undoable command [newCommand]
 * makes (a [SaveFontImportSettingsCommand]) through [execute], which writes the sidecar; the settings apply the next
 * time the font's atlas is generated.
 */
class FontImportPanel(
    private val strings: StringManager,
    private val execute: (Command) -> Unit,
    private val newCommand: (File, FontImportSettings) -> Command,
) : FileInspector {
    private val draft = FontSettingsDraft()
    private var cachedFor: Pair<File, Long>? = null
    private var cachedSettings = FontImportSettings()

    private var preview: TextureThumbnail? = null
    private var previewFor: File? = null
    private var info: FontAtlasInfo? = null
    private var infoFor: Pair<File, FontImportSettings>? = null

    /** Uploads the preview pixels; replaced in tests, which have no GL context. */
    internal var upload: (ThumbnailPixels) -> TextureThumbnail = ThumbnailScaler::upload

    override fun handles(file: File): Boolean = isFontFile(file)

    override fun render(file: File) {
        draft.show(file, stored(file))
        ImGui.text("${Icons.FILE_FONT} ${file.name}")
        ImGui.separator()
        ImGui.spacing()

        val thumb = previewTexture(file)
        if (thumb != null) ImGui.image(thumb.texId, thumb.width.toFloat(), thumb.height.toFloat(), 0f, 0f, 1f, 1f)
        else MImGui.warningText("${Icons.INFO} ${s("lbl.font_import.unreadable")}")
        ImGui.spacing()

        var v = draft.value
        v = intRow("lbl.font_import.base_px", v.basePx, FONT_BASE_PX_RANGE) { v.copy(basePx = it) } ?: v
        v = intRow("lbl.font_import.spread", v.spread, FONT_SPREAD_RANGE) { v.copy(spread = it) } ?: v

        val widths = FONT_ATLAS_WIDTHS.map { it.toString() }.toTypedArray()
        val width = ImInt(FONT_ATLAS_WIDTHS.indexOf(v.sanitized().atlasWidth).coerceAtLeast(0))
        MImGui.propertyRow(s("lbl.font_import.atlas_width"), s("lbl.font_import.atlas_width.desc")) {
            if (ImGui.combo("##font_atlas_width", width, widths, widths.size)) v = v.copy(atlasWidth = FONT_ATLAS_WIDTHS[width.get()])
        }

        val charsets = EnumLabels.all(strings, FontCharset.entries)
        val charset = ImInt(v.charset.ordinal)
        MImGui.propertyRow(s("lbl.font_import.charset"), s("lbl.font_import.charset.desc")) {
            if (ImGui.combo("##font_charset", charset, charsets, charsets.size)) v = v.copy(charset = FontCharset.entries[charset.get()])
        }
        draft.value = v

        atlasInfo(file, v)?.let { MImGui.textDisabled(strings.getString("lbl.font_import.atlas_info", it.width, it.height, it.glyphs, it.kilobytes)) }

        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.font_import.revert", "${Icons.UNDO} ")), "btn.font_import.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.font_import.apply", "${Icons.CHECK} ")), "btn.font_import.apply")) apply(file)
        ImGui.endDisabled()
    }

    /** Runs the save command for the draft; public for the outcome test (the Apply button calls it). */
    fun apply(file: File): Boolean {
        val value = draft.value.sanitized()
        val command = newCommand(file, value)
        execute(command)
        if ((command as? ExecutionTrackedCommand)?.wasSuccessful() == false) return false
        draft.value = value
        draft.applied()
        cachedFor = null
        return true
    }

    /** The draft being edited, for tests. */
    internal val editing: FontSettingsDraft get() = draft

    /** The atlas size [settings] give [file], worked out again only when they change. */
    internal fun atlasInfo(file: File, settings: FontImportSettings): FontAtlasInfo? {
        val key = file to settings.sanitized()
        if (key != infoFor) {
            infoFor = key
            info = FontAtlasInfo.of(file, key.second)
        }
        return info
    }

    /** The sidecar's settings, read again only when the sidecar changes on disk. */
    private fun stored(file: File): FontImportSettings {
        val key = file to AssetMeta.sidecarOf(file).lastModified()
        if (key != cachedFor) {
            cachedFor = key
            cachedSettings = readFontImportSettings(file)
        }
        return cachedSettings
    }

    private fun previewTexture(file: File): TextureThumbnail? {
        if (file != previewFor) {
            preview?.texture?.close()
            previewFor = file
            preview = renderSample(file, s("lbl.font_import.sample"))?.let(upload)
        }
        return preview
    }

    /** An integer field in [range]; returns the changed settings, or null when untouched. */
    private fun intRow(key: String, value: Int, range: IntRange, change: (Int) -> FontImportSettings): FontImportSettings? {
        var result: FontImportSettings? = null
        MImGui.propertyRow(s(key), s("$key.desc")) {
            val a = intArrayOf(value)
            if (ImGui.dragInt("##$key", a, 0.5f, range.first, range.last)) result = change(a[0].coerceIn(range))
        }
        return result
    }

    private fun s(key: String) = strings.getString(key)

    companion object {
        private const val SAMPLE_PX = 28f
        private const val WIDTH = 360
        private const val HEIGHT = 96

        /** [sample] drawn in [file] over two lines, as RGBA pixels (white text, transparent background); null when the font cannot be read. */
        fun renderSample(file: File, sample: String): ThumbnailPixels? = runCatching {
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
    }
}
