package com.pafoid.skate.engine.render.rhi.gles

/**
 * GLSL ES 3.00 indexes sampler arrays with constant expressions only. This rewrites every call whose first argument
 * is a sampler array indexed by anything but an integer literal, `fn(name[idx], args)`, into a chain over the
 * array's constant indices: `(int(idx) == 0 ? fn(name[0], args) : int(idx) == 1 ? fn(name[1], args) : fn(name[2], args))`.
 * The chain keeps the call's own function and arguments, so it covers `texture` with or without a bias, `textureLod`,
 * `textureGrad`, `textureOffset`, `texelFetch`, `textureSize` and the rest, on any sampler type. Only the taken branch
 * is evaluated; the index is evaluated once per compared branch, so an index with `++` or `--` is refused.
 *
 * Any other non-constant use (an index outside a call's first argument, or the array passed whole to a function)
 * fails with the source line and the GL ES 3.0 limit, instead of the driver's own compiler error.
 *
 * Lines never move: a call spanning lines is joined onto one line and its newlines follow the closing parenthesis.
 */
internal object SamplerArrays {
    private val DECLARATION = Regex(
        """^\s*uniform\s+(?:(?:lowp|mediump|highp)\s+)?([iu]?sampler\w+)\s+(\w+)\s*\[\s*(\d+)\s*]\s*;""",
        RegexOption.MULTILINE,
    )
    private val LITERAL = Regex("""\s*\d+[uU]?\s*""")

    /** Rewrites [text]; [sourceLine] maps a 0-based line of [text] to the line the user's source names. */
    fun rewrite(text: String, sourceLine: (Int) -> Int): String {
        var out = text
        for (declaration in DECLARATION.findAll(text).toList()) {
            val name = declaration.groupValues[2]
            val size = declaration.groupValues[3].toInt()
            out = rewriteArray(out, name, size, sourceLine)
        }
        return out
    }

    private fun rewriteArray(source: String, name: String, size: Int, sourceLine: (Int) -> Int): String {
        val code = codeMask(source)
        val uses = Regex("""\b$name\b""").findAll(source).map { it.range.first }.filter { code[it] }.toList()
        var text = source
        // Last use first: the text before a use never changes, and a rewritten inner call is already constant when
        // its enclosing call is expanded.
        for (at in uses.asReversed()) {
            fun fail(why: String): Nothing = throw IllegalArgumentException(
                "GLSL line ${sourceLine(lineOf(text, at))}: sampler array '$name' $why; GLSL ES 3.00 (GL ES 3.0) " +
                    "indexes sampler arrays with constant expressions only",
            )
            if (isDeclaration(text, at)) continue
            val p = skipSpaces(text, at + name.length)
            if (p >= text.length || text[p] != '[') fail("is used without an index (passed whole to a function?)")
            val close = matching(text, p, '[', ']') ?: fail("has an unclosed index")
            val index = text.substring(p + 1, close)
            if (LITERAL.matches(index)) continue
            if ("++" in index || "--" in index) fail("is indexed with a side effect ('$index')")
            val open = skipSpacesBack(text, at - 1)
            val afterIndex = skipSpaces(text, close + 1)
            if (open < 0 || text[open] != '(' || afterIndex >= text.length || text[afterIndex] !in ",)") {
                fail("is indexed with '${index.trim()}' outside the first argument of a call")
            }
            val fnEnd = skipSpacesBack(text, open - 1)
            var fnStart = fnEnd
            while (fnStart >= 0 && (text[fnStart].isLetterOrDigit() || text[fnStart] == '_')) fnStart--
            fnStart++
            if (fnStart > fnEnd) fail("is indexed with '${index.trim()}' inside parentheses that are not a call")
            val fn = text.substring(fnStart, fnEnd + 1)
            val callEnd = matching(text, open, '(', ')') ?: fail("is used in an unclosed call")
            val rest = text.substring(close + 1, callEnd + 1)
            val newlines = text.substring(fnStart, callEnd + 1).count { it == '\n' }
            val i = "int(${index.trim().replace('\n', ' ')})"
            val oneLineRest = rest.replace('\n', ' ')
            val chain = buildString {
                append('(')
                for (k in 0 until size - 1) append("$i == $k ? $fn($name[$k]$oneLineRest : ")
                append("$fn($name[${size - 1}]$oneLineRest)")
            }
            text = text.substring(0, fnStart) + chain + "\n".repeat(newlines) + text.substring(callEnd + 1)
        }
        return text
    }

    private fun isDeclaration(text: String, at: Int): Boolean {
        val lineStart = text.lastIndexOf('\n', at - 1) + 1
        val lineEnd = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        return DECLARATION.find(line)?.groups?.get(2)?.range?.first == at - lineStart
    }

    private fun lineOf(text: String, at: Int) = text.substring(0, at).count { it == '\n' }

    private fun skipSpaces(text: String, from: Int): Int {
        var p = from
        while (p < text.length && text[p].isWhitespace()) p++
        return p
    }

    private fun skipSpacesBack(text: String, from: Int): Int {
        var p = from
        while (p >= 0 && text[p].isWhitespace()) p--
        return p
    }

    /** Index of the [close] matching the [open] at [from], or null. */
    private fun matching(text: String, from: Int, open: Char, close: Char): Int? {
        var depth = 0
        for (p in from until text.length) {
            when (text[p]) {
                open -> depth++
                close -> if (--depth == 0) return p
            }
        }
        return null
    }

    /** True where [text] is code: false inside `//` and block comments. */
    private fun codeMask(text: String): BooleanArray {
        val mask = BooleanArray(text.length) { true }
        var p = 0
        while (p < text.length) {
            if (text.startsWith("//", p)) {
                val end = text.indexOf('\n', p).let { if (it < 0) text.length else it }
                for (q in p until end) mask[q] = false
                p = end
            } else if (text.startsWith("/*", p)) {
                val end = text.indexOf("*/", p + 2).let { if (it < 0) text.length else it + 2 }
                for (q in p until end) mask[q] = false
                p = end
            } else {
                p++
            }
        }
        return mask
    }
}
