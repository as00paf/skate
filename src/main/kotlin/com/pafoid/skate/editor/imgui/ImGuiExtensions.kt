package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.assets.Assets
import imgui.ImFontAtlas
import imgui.ImFontConfig
import imgui.ImGuiIO
import imgui.ImGuiStyle
import org.joml.Vector4f

const val BASE_FONT_SIZE = 13f

const val ICON_FONT_SIZE = 14f

const val ICON_ADVANCE = 18f

const val ICON_OFFSET_Y = 2f

private val ICON_RANGES = shortArrayOf(0xe000.toShort(), 0xf8ff.toShort(), 0)

private val LATIN_EXTENDED = 0x0100..0x017f
private val GREEK = 0x0370..0x03ff
private val PUNCTUATION = 0x2010..0x20ac
private val ARROWS_AND_MATH = 0x2190..0x22ff
private val BOXES_AND_SHAPES = 0x2500..0x25ff

private val TEXT_RANGES = listOf(LATIN_EXTENDED, GREEK, PUNCTUATION, ARROWS_AND_MATH, BOXES_AND_SHAPES)
    .flatMap { listOf(it.first.toShort(), it.last.toShort()) }
    .plus(0)
    .toShortArray()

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

private fun mergeTextGlyphs(fontAtlas: ImFontAtlas, fontConfig: ImFontConfig) {
    val bytes = ImFontConfig::class.java.getResourceAsStream(Assets.Fonts.TEXT_GLYPHS_FILE)?.readAllBytes() ?: return
    fontConfig.glyphMinAdvanceX = 0f
    fontAtlas.addFontFromMemoryTTF(bytes, BASE_FONT_SIZE, fontConfig, TEXT_RANGES)
}

fun ImGuiStyle.setColor(imGuiColor: Int, color: Vector4f) {
    setColor(imGuiColor, color.x, color.y, color.z, color.w)
}

fun contextPopupId(scope: String, key: Any? = null): String =
    if (key == null) "##ctx_$scope" else "##ctx_${scope}_$key"
