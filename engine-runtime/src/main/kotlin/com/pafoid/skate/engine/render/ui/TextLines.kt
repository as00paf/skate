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

/**
 * [text] with a line break in place of the spaces where a line would be wider than [width]. A word that is wider on its
 * own is broken between two letters; the line breaks of [text] stay.
 */
internal fun wrapTextLines(text: String, width: Float, measure: (String) -> Float): String {
    val lines = mutableListOf<String>()
    forEachTextLine(text) { start, end ->
        var line = ""
        for (word in text.substring(start, end).split(' ')) {
            val joined = if (line.isEmpty()) word else "$line $word"
            if (measure(joined) <= width) {
                line = joined
                continue
            }
            if (line.isNotEmpty()) lines += line
            line = word
            while (measure(line) > width) {
                val cut = lettersThatFit(line, width, measure)
                if (cut == line.length) break
                lines += line.substring(0, cut)
                line = line.substring(cut)
            }
        }
        lines += line
    }
    return lines.joinToString("\n")
}

/** At least one letter, so that a line narrower than any letter still ends. */
private fun lettersThatFit(word: String, width: Float, measure: (String) -> Float): Int {
    var end = word.offsetByCodePoints(0, 1)
    while (end < word.length) {
        val next = word.offsetByCodePoints(end, 1)
        if (measure(word.substring(0, next)) > width) break
        end = next
    }
    return end
}
