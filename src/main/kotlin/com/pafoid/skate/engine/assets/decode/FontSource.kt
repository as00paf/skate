package com.pafoid.skate.engine.assets.decode

import java.io.File

/** A glyph to draw: its pen origin on the baseline at [x], [y] (pixels, y down). */
class PlacedGlyph(val codePoint: Int, val x: Float, val y: Float)

/** One typeface at one pixel size: metrics and an anti-aliased rasterizer, for SDF atlases. */
interface FontFace {
    /** Pixels above the baseline. */
    val ascent: Int

    /** Pixels below the baseline. */
    val descent: Int

    fun canDisplay(codePoint: Int): Boolean

    /** Pen advance of [codePoint] in pixels. */
    fun advance(codePoint: Int): Float

    /** An 8-bit coverage image of [width] x [height] (row by row, top first) with every glyph of [glyphs] drawn white. */
    fun rasterize(width: Int, height: Int, glyphs: List<PlacedGlyph>): ByteArray
}

/** Font loading at run time (TLG-12 §6 slice 4): Java2D on the desktop. */
interface FontSource {
    /** The TrueType or OpenType [file] at [px] pixels, or the default UI face (bold sans serif) when null. */
    fun open(file: File?, px: Int): FontFace
}
