package com.pafoid.skate.engine.input

/**
 * When the cursor is captured for mouse look. While a player is being looked after ([update]'s `wanted`), the cursor
 * is captured; Esc gives it back until the next click in the game view. Losing `wanted` (Stop, pause, a modal menu,
 * another camera) releases it and forgets the Esc, so the next Play or Resume captures without a click.
 * Only changes it made itself are undone: a cursor it never captured is never released.
 */
class CursorCapture {
    /** Off: never captures, and releases a capture it holds. */
    var enabled: Boolean = true

    var captured: Boolean = false
        private set

    private var dismissed = false

    /** The mode to apply this frame, or null to leave the cursor as it is. */
    fun update(wanted: Boolean, escapePressed: Boolean, clickedInView: Boolean): CursorMode? {
        if (!enabled || !wanted) {
            dismissed = false
            return release()
        }
        if (captured) {
            if (!escapePressed) return null
            dismissed = true
            return release()
        }
        if (dismissed && !clickedInView) return null
        dismissed = false
        captured = true
        return CursorMode.CAPTURED
    }

    private fun release(): CursorMode? {
        if (!captured) return null
        captured = false
        return CursorMode.NORMAL
    }
}
