package com.pafoid.skate.editor.ui.windows.assetBrowser

object TileName {
    private const val ELLIPSIS = "…"
    private const val MAX_LINES = 2
    private const val SEPARATORS = "_-. "

    private fun startsWord(text: String, i: Int) = text[i].isUpperCase() && text[i - 1].isLowerCase()

    fun pieces(name: String): List<String> {
        val base = name.substringBeforeLast('.', name).ifEmpty { name }
        val out = ArrayList<String>()
        val current = StringBuilder()
        for ((i, c) in base.withIndex()) {
            if (i > 0 && startsWord(base, i) && current.isNotEmpty()) { out += current.toString(); current.clear() }
            current.append(c)
            if (c in SEPARATORS) { out += current.toString(); current.clear() }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    fun lines(name: String, width: Float, measure: (String) -> Float): List<String> {
        val pieces = pieces(name)
        val lines = ArrayList<String>()
        var line = ""
        var index = 0
        while (index < pieces.size && lines.size < MAX_LINES - 1) {
            val piece = pieces[index]
            if (line.isNotEmpty() && measure(line + piece) > width) { lines += line.trimEnd(); line = ""; continue }
            line += piece
            index++
        }
        val rest = line + pieces.drop(index).joinToString("")
        lines += middleEllipsis(rest, width, measure)
        return lines.filter { it.isNotEmpty() }
    }

    fun middleEllipsis(text: String, width: Float, measure: (String) -> Float): String {
        if (measure(text) <= width) return text
        var fits = ELLIPSIS
        var low = 2
        var high = text.length - 1
        while (low <= high) {
            val keep = (low + high) / 2
            val head = (keep + 1) / 2
            val candidate = text.take(head) + ELLIPSIS + text.takeLast(keep - head)
            if (measure(candidate) <= width) {
                fits = candidate
                low = keep + 1
            } else {
                high = keep - 1
            }
        }
        return fits
    }
}
