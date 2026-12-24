package com.pafoid.skate.engine.render.marks

/** The bullet hole pictures, two by two in one texture drawn by `tools/scripts/bullet_holes.py`. */
enum class HoleTexture {
    /** Any other material. */
    DEFAULT,
    WOOD,
    METAL,
    CONCRETE,
    ;

    internal val u: Float get() = (ordinal % CELLS_ACROSS) * CELL_SIZE
    internal val v: Float get() = (ordinal / CELLS_ACROSS) * CELL_SIZE

    internal companion object {
        private const val CELLS_ACROSS = 2

        /** In texture coordinates. */
        const val CELL_SIZE = 1f / CELLS_ACROSS
    }
}
