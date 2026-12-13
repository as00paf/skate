package com.pafoid.skate.editor.imgui

import imgui.ImFontConfig
import imgui.ImGuiIO
import imgui.ImGuiStyle
import org.joml.Vector4f

/** Pixel size of ImGui's default font, the editor's text font. */
const val BASE_FONT_SIZE = 13f

/** Pixel size of the icon font merged into it: icon glyphs are taller than a text line. */
const val ICON_FONT_SIZE = 14f

fun ImGuiIO.loadFonts(fontsFile:String) {
    val fontAtlas = fonts
    val fontConfig = ImFontConfig()

    fontAtlas.addFontDefault()

    fontConfig.mergeMode = true
    fontConfig.pixelSnapH = true
    fontConfig.glyphMinAdvanceX = ICON_FONT_SIZE

    val iconRanges = shortArrayOf(0xe000.toShort(), 0xf8ff.toShort(), 0)
    fontAtlas.addFontFromFileTTF(fontsFile, ICON_FONT_SIZE, fontConfig, iconRanges)

    fontAtlas.build()
    fontConfig.destroy()
}

fun ImGuiIO.loadFonts(fontsByteArray: ByteArray) {
    val fontAtlas = fonts
    val fontConfig = ImFontConfig()

    fontAtlas.addFontDefault()

    fontConfig.mergeMode = true
    fontConfig.pixelSnapH = true
    fontConfig.glyphMinAdvanceX = ICON_FONT_SIZE

    val iconRanges = shortArrayOf(0xe000.toShort(), 0xf8ff.toShort(), 0)
    fontAtlas.addFontFromMemoryTTF(fontsByteArray, ICON_FONT_SIZE, fontConfig, iconRanges)

    fontAtlas.build()
    fontConfig.destroy()
}

fun ImGuiStyle.setColor(imGuiColor: Int, color: Vector4f) {
    setColor(imGuiColor, color.x, color.y, color.z, color.w)
}

fun contextPopupId(scope: String, key: Any? = null): String =
    if (key == null) "##ctx_$scope" else "##ctx_${scope}_$key"
