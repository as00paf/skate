package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.animation.WarpWindow
import kotlinx.serialization.Serializable

/**
 * A warp window in a `.skanim` clip (ANI-47): from [start] to [end] seconds, the root motion bends so that the root at
 * [end] lands on the warp target named [name]. [horizontal], [vertical] and [yaw] choose what may bend (a vault bends
 * along the ground and turns; a climb also bends up). Without a target the clip plays as authored.
 */
@Serializable
data class SkWarpWindow(
    val name: String,
    val start: Float,
    val end: Float,
    val horizontal: Boolean = true,
    val vertical: Boolean = false,
    val yaw: Boolean = true,
) {
    fun toRuntime() = WarpWindow(name, start, end, horizontal, vertical, yaw)
}

/** Pure edits of a clip's warp windows; each returns the clip unchanged when the edit does not apply. */
object WarpEditing {
    /** Shortest window, in seconds. */
    const val MIN_LENGTH = 1f / 120f

    /** A name not used by another window: [base], else `base 2`, `base 3`, ... */
    fun freeName(clip: SkClip, base: String = "warp"): String {
        val b = base.trim().ifBlank { "warp" }
        if (clip.warpWindow(b) == null) return b
        var i = 2
        while (clip.warpWindow("$b $i") != null) i++
        return "$b $i"
    }

    /** Adds a window [name] over [start]..[end] (ordered and clamped to the clip). Blank or taken names do nothing. */
    fun add(clip: SkClip, name: String, start: Float, end: Float): SkClip {
        val n = name.trim()
        if (n.isEmpty() || clip.warpWindow(n) != null) return clip
        val (a, b) = range(clip, start, end) ?: return clip
        return clip.copy(warpWindows = (clip.warpWindows + SkWarpWindow(n, a, b)).sortedBy { it.start })
    }

    fun remove(clip: SkClip, name: String): SkClip = clip.copy(warpWindows = clip.warpWindows.filterNot { it.name == name })

    fun rename(clip: SkClip, from: String, to: String): SkClip {
        val n = to.trim()
        if (n.isEmpty() || n == from || clip.warpWindow(n) != null) return clip
        return clip.mapWarpWindow(from) { it.copy(name = n) }
    }

    /** Moves the window's ends to [start]..[end] (ordered, clamped to the clip, at least [MIN_LENGTH] long). */
    fun setRange(clip: SkClip, name: String, start: Float, end: Float): SkClip {
        val (a, b) = range(clip, start, end) ?: return clip
        return clip.mapWarpWindow(name) { it.copy(start = a, end = b) }.let { it.copy(warpWindows = it.warpWindows.sortedBy { w -> w.start }) }
    }

    fun setAxes(clip: SkClip, name: String, horizontal: Boolean, vertical: Boolean, yaw: Boolean): SkClip =
        clip.mapWarpWindow(name) { it.copy(horizontal = horizontal, vertical = vertical, yaw = yaw) }

    private fun range(clip: SkClip, start: Float, end: Float): Pair<Float, Float>? {
        var a = minOf(start, end).coerceIn(0f, clip.duration)
        var b = maxOf(start, end).coerceIn(0f, clip.duration)
        if (b - a < MIN_LENGTH) {
            if (clip.duration < MIN_LENGTH) return null
            b = (a + MIN_LENGTH).coerceAtMost(clip.duration)
            a = b - MIN_LENGTH
        }
        return a to b
    }

    /** Windows stretched by [factor] with the clip (retime). */
    fun retime(windows: List<SkWarpWindow>, factor: Float) = windows.map { it.copy(start = it.start * factor, end = it.end * factor) }

    /** Windows after the clip is cut at [duration]: those starting past it go, the rest end at it at most. */
    fun cutAfter(windows: List<SkWarpWindow>, duration: Float) =
        windows.filter { it.start < duration - MIN_LENGTH }.map { it.copy(end = minOf(it.end, duration)) }

    /** Windows after keeping only [a]..[b] of the clip and moving it to time 0. */
    fun trim(windows: List<SkWarpWindow>, a: Float, b: Float) = windows
        .filter { it.end > a + MIN_LENGTH && it.start < b - MIN_LENGTH }
        .map { it.copy(start = maxOf(it.start, a) - a, end = minOf(it.end, b) - a) }
}
