package com.pafoid.skate.cli

import java.io.File

private val STYLES = listOf<(String) -> String>({ it.replace("\\", "\\\\") }, { it }, { it.replace('\\', '/') })

internal class PathSwap(from: List<File>, to: File, pattern: (String) -> String) {
    private val swaps = STYLES.flatMap { style ->
        from.map { style(it.path) }.distinct().map { pattern(Regex.escape(it)) to style(to.path) }
    }.distinct().map { (path, replacement) ->
        Regex(path, RegexOption.IGNORE_CASE) to Regex.escapeReplacement(replacement)
    }

    fun apply(text: String): String =
        swaps.fold(text) { result, (path, replacement) -> path.replace(result, replacement) }
}
