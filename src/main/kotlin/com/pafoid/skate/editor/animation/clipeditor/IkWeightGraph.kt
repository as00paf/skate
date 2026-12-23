package com.pafoid.skate.editor.animation.clipeditor

class IkWeightGraph(private val top: Float, private val height: Float) {
    private val span: Float get() = (height - 2 * PAD).coerceAtLeast(1f)

    fun weightToY(weight: Float): Float = top + PAD + (1f - weight.coerceIn(0f, 1f)) * span

    fun yToWeight(y: Float): Float {
        val w = (1f - (y - top - PAD) / span).coerceIn(0f, 1f)
        return Math.round(w / STEP) * STEP
    }

    companion object {
        const val PAD = 10f
        const val STEP = 0.01f
    }
}
