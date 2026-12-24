package com.pafoid.skate.editor.ui.windows.project

object SeedRowLayout {
    const val MIN_FIELD_WIDTH = 80f

    data class Layout(val fieldWidth: Float, val buttonOnSameLine: Boolean)

    fun compute(available: Float, buttonWidth: Float, spacing: Float): Layout {
        val beside = available - buttonWidth - spacing
        return if (beside >= MIN_FIELD_WIDTH) Layout(beside, true)
        else Layout(available.coerceAtLeast(1f), false)
    }
}
