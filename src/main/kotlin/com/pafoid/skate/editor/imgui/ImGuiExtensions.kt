package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.assets.Assets
import imgui.ImFontAtlas
import imgui.ImFontConfig
import imgui.ImGuiIO
import imgui.ImGuiStyle
import org.joml.Vector4f

/** Pixel size of ImGui's default font, the editor's text font. */
const val BASE_FONT_SIZE = 13f

/** Pixel size of the icon font merged into it: icon glyphs are taller than a text line. */
const val ICON_FONT_SIZE = 14f

const val ICON_ADVANCE = 18f

const val ICON_OFFSET_Y = 2f

private val ICON_RANGES = shortArrayOf(0xe000.toShort(), 0xf8ff.toShort(), 0)

fun ImGuiIO.loadFonts(fontsFile: String) =
    loadFonts { atlas, config -> atlas.addFontFromFileTTF(fontsFile, ICON_FONT_SIZE, config, ICON_RANGES) }

fun ImGuiIO.loadFonts(fontsByteArray: ByteArray) =
    loadFonts { atlas, config -> atlas.addFontFromMemoryTTF(fontsByteArray, ICON_FONT_SIZE, config, ICON_RANGES) }

private fun ImGuiIO.loadFonts(addIcons: (ImFontAtlas, ImFontConfig) -> Unit) {
    val fontAtlas = fonts
    val fontConfig = ImFontConfig()

    fontAtlas.addFontDefault()

    fontConfig.mergeMode = true
    fontConfig.pixelSnapH = true
    fontConfig.glyphMinAdvanceX = ICON_ADVANCE
    fontConfig.glyphMaxAdvanceX = ICON_ADVANCE
    fontConfig.setGlyphOffset(0f, ICON_OFFSET_Y)
    addIcons(fontAtlas, fontConfig)
    fontConfig.setGlyphOffset(0f, 0f)
    fontConfig.glyphMaxAdvanceX = Float.MAX_VALUE
    mergeTextGlyphs(fontAtlas, fontConfig)

    fontAtlas.build()
    fontConfig.destroy()
}

/** ImGui's default font has no U+2026 and draws `?` for it; truncated paths and "Open…" labels use it. */
private fun mergeTextGlyphs(fontAtlas: ImFontAtlas, fontConfig: ImFontConfig) {
    val bytes = ImFontConfig::class.java.getResourceAsStream(Assets.Fonts.TEXT_GLYPHS_FILE)?.readAllBytes() ?: return
    fontConfig.glyphMinAdvanceX = 0f
    fontAtlas.addFontFromMemoryTTF(bytes, BASE_FONT_SIZE, fontConfig, shortArrayOf(0x2026, 0x2026, 0))
}

fun ImGuiStyle.setColor(imGuiColor: Int, color: Vector4f) {
    setColor(imGuiColor, color.x, color.y, color.z, color.w)
}

fun contextPopupId(scope: String, key: Any? = null): String =
    if (key == null) "##ctx_$scope" else "##ctx_${scope}_$key"
