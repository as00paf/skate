package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.scripting.TokenKind
import imgui.ImGui

internal object SyntaxColors {
    val plain = ImGui.colorConvertFloat4ToU32(0.86f, 0.86f, 0.86f, 1f)
    val keyword = ImGui.colorConvertFloat4ToU32(0.80f, 0.47f, 0.76f, 1f)
    val string = ImGui.colorConvertFloat4ToU32(0.60f, 0.78f, 0.45f, 1f)
    val comment = ImGui.colorConvertFloat4ToU32(0.45f, 0.52f, 0.45f, 1f)
    val number = ImGui.colorConvertFloat4ToU32(0.82f, 0.68f, 0.40f, 1f)
    val annotation = ImGui.colorConvertFloat4ToU32(0.90f, 0.80f, 0.40f, 1f)
    val lineNumber = ImGui.colorConvertFloat4ToU32(0.5f, 0.5f, 0.5f, 1f)
    val errorText = ImGui.colorConvertFloat4ToU32(1f, 0.35f, 0.35f, 1f)
    val errorLine = ImGui.colorConvertFloat4ToU32(0.8f, 0.1f, 0.1f, 0.18f)
    val caret = ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 1f)
    val runtimeMarker = ImGui.colorConvertFloat4ToU32(1f, 0.6f, 0.2f, 1f)
    val match = ImGui.colorConvertFloat4ToU32(0.9f, 0.8f, 0.2f, 0.25f)
    val currentMatch = ImGui.colorConvertFloat4ToU32(0.9f, 0.6f, 0.1f, 0.55f)

    fun of(kind: TokenKind) = when (kind) {
        TokenKind.KEYWORD -> keyword
        TokenKind.STRING -> string
        TokenKind.COMMENT -> comment
        TokenKind.NUMBER -> number
        TokenKind.ANNOTATION -> annotation
        TokenKind.PLAIN -> plain
    }
}
