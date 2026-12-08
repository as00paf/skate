package com.pafoid.skate.editor.animation.clipeditor

/**
 * Vertical axis of the IK weights graph (ANI-32): weight 0 at the bottom, 1 at the top, with [PAD] pixels kept free
 * above and below so keys at 0 and 1 stay clickable. [top] and [height] are the plot's screen rectangle.
 */
class IkWeightGraph(private val top: Float, private val height: Float) {
    private val span: Float get() = (height - 2 * PAD).coerceAtLeast(1f)

    fun weightToY(weight: Float): Float = top + PAD + (1f - weight.coerceIn(0f, 1f)) * span

    /** Weight under screen [y], clamped to 0..1 and rounded to [STEP] so drags land on tidy values. */
    fun yToWeight(y: Float): Float {
        val w = (1f - (y - top - PAD) / span).coerceIn(0f, 1f)
        return Math.round(w / STEP) * STEP
    }

    companion object {
        const val PAD = 10f
        const val STEP = 0.01f
    }
}
