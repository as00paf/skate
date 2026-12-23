package com.pafoid.skate.editor.animation.controllereditor

import kotlin.math.floor

object AnimatorLayout {
    const val LEFT_EMS = 17f
    const val RIGHT_EMS = 22f
    const val LEFT_SHARE = 0.3f
    const val RIGHT_SHARE = 0.36f
    const val MIN_PANEL_HEIGHT_EMS = 8f
    const val MIN_VALUE_EMS = 4.5f
    const val MIN_TEXT_EMS = 4f

    data class PanelWidths(val left: Float, val canvas: Float, val right: Float)

    fun panelWidths(available: Float, fontSize: Float, spacing: Float): PanelWidths {
        val room = (available - spacing * 2f).coerceAtLeast(3f)
        val left = floor(minOf(fontSize * LEFT_EMS, available * LEFT_SHARE)).coerceAtLeast(1f)
        val right = floor(minOf(fontSize * RIGHT_EMS, available * RIGHT_SHARE)).coerceAtLeast(1f)
        val canvas = floor(room - left - right).coerceAtLeast(1f)
        return PanelWidths(left, canvas, right)
    }

    fun share(available: Float, preferred: Float): Float = floor(minOf(preferred, available)).coerceAtLeast(1f)

    fun wrapWords(text: String, maxWidth: Float, width: (String) -> Float): String {
        if (width(text) <= maxWidth || ' ' !in text) return text
        val lines = mutableListOf<String>()
        var line = ""
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (line.isEmpty() || width(candidate) <= maxWidth) line = candidate
            else { lines += line; line = word }
        }
        if (line.isNotEmpty()) lines += line
        return lines.joinToString("\n")
    }
}
