package com.pafoid.skate.engine.gameplay.skate.input

import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import org.joml.Vector2f
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Reads the Flick-it tricks from the path of the trick stick, as in EA's Skate: pulled back, then flicked up (ollie),
 * up-right (kickflip), up-left (heelflip) or rolled along the rim to a side (shove-it; a 360 when it came from the
 * other side). The rim tells a shove-it from a flip: a flick to an upper corner crosses the middle near the centre.
 */
internal class FlickItReader {
    private val previous = Vector2f()
    private var lastBack = Float.NEGATIVE_INFINITY
    private var lastRight = Float.NEGATIVE_INFINITY
    private var lastLeft = Float.NEGATIVE_INFINITY

    fun reset() {
        previous.zero()
        lastBack = Float.NEGATIVE_INFINITY
        lastRight = Float.NEGATIVE_INFINITY
        lastLeft = Float.NEGATIVE_INFINITY
    }

    /** One call per frame; the trick of this frame, or null. */
    fun read(stick: Vector2f, time: Float, s: TrickInputSettings): TrickType? {
        var trick: TrickType? = null
        if (stick.y <= -s.preload) {
            lastBack = time
        } else {
            if (time - lastBack <= s.flick.windowSec) trick = flick(stick, time, s)
            trackSides(stick, time, s)
        }
        previous.set(stick)
        return trick
    }

    /** Through the centre a turn starts over. */
    private fun trackSides(stick: Vector2f, time: Float, s: TrickInputSettings) {
        val radius = stick.length()
        when {
            radius < s.flick.deadZone -> {
                lastRight = Float.NEGATIVE_INFINITY
                lastLeft = Float.NEGATIVE_INFINITY
            }
            radius < s.sideRadius || abs(stick.y) > SIDE_HALF_HEIGHT -> Unit
            stick.x > 0f -> lastRight = time
            else -> lastLeft = time
        }
    }

    private fun flick(stick: Vector2f, time: Float, s: TrickInputSettings): TrickType? {
        val crossing = crossing(stick)
        if (abs(crossing) >= s.sideRadius) return shoveIt(right = crossing > 0f, time, s)
        if (stick.length() < s.flick.endRadius) return null
        val elevation = Math.toDegrees(atan2(stick.y, abs(stick.x)).toDouble()).toFloat()
        return when {
            elevation < SIDE_FROM_DEG -> null
            elevation < SIDE_TO_DEG -> shoveIt(right = stick.x > 0f, time, s)
            elevation >= UP_FROM_DEG -> TrickType.OLLIE
            stick.x > 0f -> TrickType.KICKFLIP
            else -> TrickType.HEELFLIP
        }
    }

    /** Where the stick went from the lower to the upper half since the last frame: x, or 0 when it did not. */
    private fun crossing(stick: Vector2f): Float {
        if (previous.y >= 0f || stick.y < 0f) return 0f
        val share = -previous.y / (stick.y - previous.y)
        return previous.x + (stick.x - previous.x) * share
    }

    private fun shoveIt(right: Boolean, time: Float, s: TrickInputSettings): TrickType {
        val cameFromOther = time - (if (right) lastLeft else lastRight) <= s.flick.windowSec * HALF_CIRCLE_WINDOWS
        return when {
            right && cameFromOther -> TrickType.THREE_SIXTY_SHOVE_IT
            right -> TrickType.SHOVE_IT
            cameFromOther -> TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT
            else -> TrickType.FRONTSIDE_SHOVE_IT
        }
    }

    private companion object {
        /** Degrees above the horizontal, on either side. */
        const val SIDE_FROM_DEG = -30f
        const val SIDE_TO_DEG = 15f
        const val UP_FROM_DEG = 67.5f

        /** Stick y, either way, within which the stick is at a side. */
        const val SIDE_HALF_HEIGHT = 0.5f

        /** A half circle is two quarters, each with its own window. */
        const val HALF_CIRCLE_WINDOWS = 2f
    }
}
