package com.pafoid.skate.engine.render.renderer.passes

import org.joml.Vector3f

/**
 * Style of the selection outline (REN-57): selected objects are drawn a second time as a hull grown along their
 * normals with front faces culled, in a flat [color], so only a rim of [width] world units shows and the surface
 * stays visible. The editor copies its settings in; a [width] of 0 turns the outline off.
 */
object SelectionOutline {
    const val DEFAULT_WIDTH = 0.03f
    const val MAX_WIDTH = 0.5f
    val DEFAULT_COLOR = floatArrayOf(1f, 0.6f, 0.1f)

    @Volatile
    var width: Float = DEFAULT_WIDTH
        private set

    /** Shared with the draw loop, which only reads it. */
    val color = Vector3f(DEFAULT_COLOR[0], DEFAULT_COLOR[1], DEFAULT_COLOR[2])

    val enabled: Boolean get() = width > 0f

    fun configure(width: Float, r: Float, g: Float, b: Float) {
        this.width = if (width.isNaN()) DEFAULT_WIDTH else width.coerceIn(0f, MAX_WIDTH)
        color.set(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }
}
