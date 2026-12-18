package com.pafoid.skate.engine.project

import kotlinx.serialization.Serializable

/** [ADAPTIVE] renders at the window's ratio; [FIXED] letterboxes the game to [DisplaySettings.fixedAspect]. */
@Serializable
enum class AspectMode { ADAPTIVE, FIXED }

/**
 * How the exported game fills its window. With [AspectMode.FIXED] the game renders into the largest
 * centred rect of [fixedAspect] (width / height) and the rest of the window is cleared to [barColor] (`#RRGGBB`).
 * Packed with the project in `game.bin`, like the resolution and fullscreen settings.
 */
@Serializable
data class DisplaySettings(
    val aspectMode: AspectMode = AspectMode.ADAPTIVE,
    val fixedAspect: Float = DEFAULT_ASPECT,
    val barColor: String = DEFAULT_BAR_COLOR,
) {
    /** The ratio the game is locked to, or 0 for the window's own (adaptive, or an unusable [fixedAspect]). */
    val lockedAspect: Float
        get() = if (aspectMode == AspectMode.FIXED && fixedAspect.isFinite() && fixedAspect > 0f) fixedAspect else 0f

    /** [barColor] as opaque RGBA in 0..1; black when it does not parse. */
    fun barRgba(): FloatArray = parseColor(barColor) ?: floatArrayOf(0f, 0f, 0f, 1f)

    companion object {
        const val DEFAULT_ASPECT = 16f / 9f
        const val DEFAULT_BAR_COLOR = "#000000"

        private val RATIO = Regex("""^\s*(\d+(?:\.\d+)?)\s*[:/x]\s*(\d+(?:\.\d+)?)\s*$""")
        private val HEX = Regex("""^#?([0-9a-fA-F]{6})$""")

        /** `16:9`, `16/9`, `21x9` or a decimal ratio such as `1.7778`; null when it is not a positive ratio. */
        fun parseAspect(text: String): Float? {
            val ratio = RATIO.matchEntire(text)
            val value = if (ratio != null) {
                val (w, h) = ratio.destructured
                w.toFloat() / h.toFloat()
            } else {
                text.trim().toFloatOrNull()
            }
            return value?.takeIf { it.isFinite() && it > 0f }
        }

        /** `#RRGGBB` (the `#` is optional) as opaque RGBA in 0..1; null when it does not parse. */
        fun parseColor(text: String): FloatArray? {
            val hex = HEX.matchEntire(text.trim())?.groupValues?.get(1) ?: return null
            val rgb = hex.toInt(16)
            return floatArrayOf((rgb shr 16 and 0xFF) / 255f, (rgb shr 8 and 0xFF) / 255f, (rgb and 0xFF) / 255f, 1f)
        }

        /** [text] as the canonical `#RRGGBB` (upper case); null when it does not parse. */
        fun normalizeColor(text: String): String? =
            HEX.matchEntire(text.trim())?.groupValues?.get(1)?.let { "#" + it.uppercase() }
    }
}
