package com.pafoid.skate.engine.render.renderer.passes

/** Separate from the editor's [GraphicsQuality] so the engine does not depend on the editor. */
enum class PostProcessQuality {
    LOW,
    MEDIUM,
    HIGH,
    ULTRA;

    companion object {
        val DEFAULT = MEDIUM

        /** Unknown names give [DEFAULT]. */
        fun fromGraphicsQuality(name: String): PostProcessQuality = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }
}
