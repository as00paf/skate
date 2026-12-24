package com.pafoid.skate.engine.input

private const val KEYPAD_FIRST = 320
private const val KEYPAD_ENTER = 335
private const val KEYPAD_LAST = 336
private const val LAST_PRINTING_KEY = 162
private const val BACKSPACE = 259

/**
 * Keeps the keys the player types into a game text field away from the game. While [typing] is true every key reads as
 * up, except Escape, and except the keys that write nothing (Enter, Tab, arrows) for actions of [InputContext.UI], so
 * menus are still navigated. A key still held when typing ends stays hidden until it is let go.
 */
class TypingGate(private val raw: RawInput, private val typing: () -> Boolean) {
    private val hidden = BooleanArray(KEY_CODES.last + 1)
    private var hiddenCount = 0

    /** Whether the game types this frame: [typing] as the last [update] saw it. */
    var isTyping: Boolean = false
        private set

    /** Once per frame, after the devices are polled and before anything asks [hides]. */
    fun update() {
        isTyping = typing()
        if (!isTyping && hiddenCount == 0) return
        hiddenCount = 0
        for (key in KEY_CODES) {
            hidden[key] = (isTyping || hidden[key]) && raw.isKeyDown(key)
            if (hidden[key]) hiddenCount++
        }
    }

    /** True when [key] must read as up for an action of [context], or for a direct read when that is null. */
    fun hides(key: Int, context: InputContext? = null): Boolean {
        val held = isTyping || (hiddenCount > 0 && hidden.getOrElse(key) { false })
        return held && key != Keys.ESCAPE && (context != InputContext.UI || writes(key))
    }

    private fun writes(key: Int): Boolean = key <= LAST_PRINTING_KEY || key == BACKSPACE ||
        (key in KEYPAD_FIRST..KEYPAD_LAST && key != KEYPAD_ENTER)
}
