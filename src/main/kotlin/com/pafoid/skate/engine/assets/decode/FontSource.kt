package com.pafoid.skate.engine.assets.decode

import java.io.File

/** Pen origin on the baseline, in pixels, y down. */
class PlacedGlyph(val codePoint: Int, val x: Float, val y: Float)

interface FontFace {
    /** Pixels above the baseline. */
    val ascent: Int

    /** Pixels below the baseline. */
    val descent: Int

    fun canDisplay(codePoint: Int): Boolean

    fun advance(codePoint: Int): Float

    /** 8-bit coverage, rows top first, glyphs drawn white. */
    fun rasterize(width: Int, height: Int, glyphs: List<PlacedGlyph>): ByteArray
}

interface FontSource {
    /** Null [file] opens the default UI face (bold sans serif). */
    fun open(file: File?, px: Int): FontFace
}
