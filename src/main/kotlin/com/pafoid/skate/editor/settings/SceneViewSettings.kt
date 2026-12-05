package com.pafoid.skate.editor.settings

import com.pafoid.skate.engine.render.renderer.passes.SelectionOutline
import kotlinx.serialization.Serializable

/**
 * Snap steps used while the toolbar's Snap toggle is on (EDT-57); each in the editor's world units, except [ui]
 * which is in canvas units for the UI rect gizmo (EDT-75).
 */
@Serializable
data class GizmoSnapSettings(
    val translate: Float = DEFAULT_TRANSLATE,
    val rotateDegrees: Float = DEFAULT_ROTATE_DEGREES,
    val scale: Float = DEFAULT_SCALE,
    val ui: Float = DEFAULT_UI,
) {
    /** Steps clamped to their editable ranges (a hand-edited config can hold anything). */
    fun sanitized() = GizmoSnapSettings(
        translate.coerceIn(MIN_STEP, MAX_TRANSLATE),
        rotateDegrees.coerceIn(MIN_STEP, MAX_ROTATE_DEGREES),
        scale.coerceIn(MIN_STEP, MAX_SCALE),
        ui.coerceIn(MIN_UI, MAX_UI),
    )

    companion object {
        const val DEFAULT_TRANSLATE = 0.5f
        const val DEFAULT_ROTATE_DEGREES = 15f
        const val DEFAULT_SCALE = 0.1f
        const val MIN_STEP = 0.001f
        const val MAX_TRANSLATE = 100f
        const val MAX_ROTATE_DEGREES = 180f
        const val MAX_SCALE = 10f
        const val DEFAULT_UI = 10f
        const val MIN_UI = 1f
        const val MAX_UI = 200f
    }
}

/** The editor camera's feel (EDT-57): fly speed in world units per second and a mouse-look multiplier. */
@Serializable
data class EditorCameraSettings(
    val moveSpeed: Float = DEFAULT_MOVE_SPEED,
    val lookSensitivity: Float = DEFAULT_LOOK_SENSITIVITY,
) {
    fun sanitized() = EditorCameraSettings(
        moveSpeed.coerceIn(MIN_MOVE_SPEED, MAX_MOVE_SPEED),
        lookSensitivity.coerceIn(MIN_LOOK_SENSITIVITY, MAX_LOOK_SENSITIVITY),
    )

    companion object {
        const val DEFAULT_MOVE_SPEED = 6f
        const val DEFAULT_LOOK_SENSITIVITY = 1f
        const val MIN_MOVE_SPEED = 0.5f
        const val MAX_MOVE_SPEED = 100f
        const val MIN_LOOK_SENSITIVITY = 0.1f
        const val MAX_LOOK_SENSITIVITY = 5f
    }
}

/**
 * Selection outline (REN-58): [widthPx] of the selected outline and [hoverWidthPx] of the hover outline in screen
 * pixels (0 draws none), [color] as RGB in 0..1 for both, [hoverOpacity] of the hover outline in 0..1.
 */
@Serializable
data class SelectionOutlineSettings(
    val widthPx: Float = DEFAULT_WIDTH,
    val color: List<Float> = DEFAULT_COLOR,
    val hoverWidthPx: Float = DEFAULT_HOVER_WIDTH,
    val hoverOpacity: Float = DEFAULT_HOVER_OPACITY,
) {
    fun sanitized() = SelectionOutlineSettings(
        width(widthPx, DEFAULT_WIDTH),
        if (color.size == 3) color.map { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) } else DEFAULT_COLOR,
        width(hoverWidthPx, DEFAULT_HOVER_WIDTH),
        if (hoverOpacity.isNaN()) DEFAULT_HOVER_OPACITY else hoverOpacity.coerceIn(0f, 1f),
    )

    private fun width(value: Float, default: Float) = if (value.isNaN()) default else value.coerceIn(0f, MAX_WIDTH)

    companion object {
        const val DEFAULT_WIDTH = SelectionOutline.DEFAULT_WIDTH
        const val DEFAULT_HOVER_WIDTH = SelectionOutline.DEFAULT_HOVER_WIDTH
        const val DEFAULT_HOVER_OPACITY = SelectionOutline.DEFAULT_HOVER_OPACITY
        const val MAX_WIDTH = SelectionOutline.MAX_WIDTH
        val DEFAULT_COLOR = SelectionOutline.DEFAULT_COLOR.toList()
    }
}
