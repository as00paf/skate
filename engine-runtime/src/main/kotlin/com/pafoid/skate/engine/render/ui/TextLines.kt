package com.pafoid.skate.engine.render.ui

/**
 * Calls [action] with the start and the end (exclusive) of each line of [text], without allocating. `\n`, `\r\n` and
 * `\r` each end one line, so a text that ends with a break has an empty last line, and an empty text has one line.
 */
internal inline fun forEachTextLine(text: String, action: (start: Int, end: Int) -> Unit) {
    var start = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\n' || c == '\r') {
            action(start, i)
            if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
            start = i + 1
        }
        i++
    }
    action(start, text.length)
}
