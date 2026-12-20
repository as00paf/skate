package com.pafoid.skate.editor.ui.windows.assetBrowser

object TileName {
    private const val ELLIPSIS = "…"
    private const val MAX_LINES = 2
    private const val SEPARATORS = "_-. "

    private fun startsWord(text: String, i: Int) = text[i].isUpperCase() && text[i - 1].isLowerCase()

    /** Name without its extension, split into pieces at `_`, `-`, `.`, spaces and lower-to-upper case changes. */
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

    /** At most [MAX_LINES] lines no wider than [width], broken between pieces; the rest ends in a middle ellipsis. */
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
        val fits = (text.length downTo 2).asSequence().map { keep ->
            val head = (keep + 1) / 2
            if (keep == text.length) text else text.take(head) + ELLIPSIS + text.takeLast(keep - head)
        }.firstOrNull { measure(it) <= width }
        return fits ?: ELLIPSIS
    }
}
