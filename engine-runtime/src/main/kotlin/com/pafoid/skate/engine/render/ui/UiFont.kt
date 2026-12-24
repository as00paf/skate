package com.pafoid.skate.engine.render.ui

/** Sizes are line heights in pixels. A line break (`\n` or `\r\n`) in a text starts a new line below. */
interface UiFont {
    fun lineHeight(size: Float): Float = size

    /** Height of all the lines of [text]. */
    fun height(text: String, size: Float): Float {
        var lines = 0
        forEachTextLine(text) { _, _ -> lines++ }
        return lines * lineHeight(size)
    }

    /** Width of the widest line of [text]. */
    fun measure(text: String, size: Float): Float

    /** Every line starts at [x], the first one at [y]. Returns the width of the widest line. */
    fun draw(
        list: UiDrawList, text: String, x: Float, y: Float, size: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
    ): Float

    /**
     * As [draw], with every letter grown by [grow] pixels on all sides, to lie under the text as its outline or shadow.
     * A font may grow less than asked; one that cannot grow draws the letters as they are.
     */
    @Suppress("LongParameterList")
    fun drawGrown(
        list: UiDrawList, text: String, x: Float, y: Float, size: Float, grow: Float,
        r: Float, g: Float, b: Float, a: Float,
    ): Float = draw(list, text, x, y, size, r, g, b, a)
}
