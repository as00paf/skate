package com.pafoid.skate.editor.ui.windows.animation

enum class PreviewPlacement { HIDDEN, BELOW, BESIDE }

data class AnimationEditorLayout(
    val placement: PreviewPlacement,
    val sheetWidth: Float,
    val sheetHeight: Float,
    val previewWidth: Float = 0f,
    val previewHeight: Float = 0f,
) {
    companion object {
        const val GAP = 8f
        const val INSPECTOR_W = 260f
        const val MIN_SHEET_H = 230f
        const val MIN_PREVIEW_H = 140f
        const val MAX_PREVIEW_H = 360f
        const val MAX_PREVIEW_W = 360f
        private const val PREVIEW_HEIGHT_SHARE = 0.4f
        private const val PREVIEW_WIDTH_SHARE = 0.3f

        fun of(width: Float, height: Float, previewShown: Boolean): AnimationEditorLayout {
            val room = (width - INSPECTOR_W - GAP).coerceAtLeast(1f)
            return when {
                !previewShown -> AnimationEditorLayout(PreviewPlacement.HIDDEN, room, height.coerceAtLeast(1f))
                height >= MIN_SHEET_H + GAP + MIN_PREVIEW_H -> below(room, height)
                else -> beside(room, height.coerceAtLeast(1f))
            }
        }

        private fun below(room: Float, height: Float): AnimationEditorLayout {
            val highest = minOf(MAX_PREVIEW_H, height - MIN_SHEET_H - GAP)
            val previewHeight = (height * PREVIEW_HEIGHT_SHARE).coerceIn(MIN_PREVIEW_H, highest)
            return AnimationEditorLayout(PreviewPlacement.BELOW, room, height - previewHeight - GAP)
        }

        private fun beside(room: Float, height: Float): AnimationEditorLayout {
            val previewWidth = (room * PREVIEW_WIDTH_SHARE).coerceIn(1f, MAX_PREVIEW_W)
            val sheetWidth = (room - previewWidth - GAP).coerceAtLeast(1f)
            return AnimationEditorLayout(PreviewPlacement.BESIDE, sheetWidth, height, previewWidth, height)
        }
    }
}
