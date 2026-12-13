package com.pafoid.skate.engine.render.ui

/** Sizes are line heights in pixels. */
interface UiFont {
    fun lineHeight(size: Float): Float = size

    fun measure(text: String, size: Float): Float

    /** Returns the advance used. */
    fun draw(
        list: UiDrawList, text: String, x: Float, y: Float, size: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f, a: Float = 1f,
    ): Float
}
