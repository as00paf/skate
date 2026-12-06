package com.pafoid.skate.architecture

/**
 * A Kotlin source split into what the compiler reads as code and what it reads as comments (QA-26). Both strings keep
 * the source's length and line breaks: everything that is not of their kind is blanked, so a match keeps its line.
 * String and char literals are in neither, except the code inside a `${...}` template, which is code.
 */
class KotlinSourceScan(val code: String, val comments: String)

/** Splits [text] into a [KotlinSourceScan]. */
fun scanKotlinSource(text: String): KotlinSourceScan {
    val code = StringBuilder(text.length)
    val comments = StringBuilder(text.length)
    fun emit(c: Char, kind: ScanKind) {
        val keep = c == '\n' || c == '\r'
        code.append(if (keep || kind == ScanKind.CODE) c else ' ')
        comments.append(if (keep || kind == ScanKind.COMMENT) c else ' ')
    }

    // One frame per open string literal; inside a `${` template it counts the braces opened there.
    val strings = ArrayDeque<ScanStringFrame>()
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val next = text.getOrNull(i + 1)
        val top = strings.lastOrNull()
        if (top != null && !top.inTemplate) {
            when {
                top.raw && text.startsWith("\"\"\"", i) && !text.startsWith("\"\"\"\"", i) -> {
                    repeat(3) { emit(text[i + it], ScanKind.LITERAL) }; i += 3; strings.removeLast()
                }
                !top.raw && c == '\\' && next != null -> { emit(c, ScanKind.LITERAL); emit(next, ScanKind.LITERAL); i += 2 }
                !top.raw && c == '"' -> { emit(c, ScanKind.LITERAL); i++; strings.removeLast() }
                c == '$' && next == '{' -> { emit(c, ScanKind.LITERAL); emit(next, ScanKind.LITERAL); i += 2; top.inTemplate = true; top.braces = 0 }
                else -> { emit(c, ScanKind.LITERAL); i++ }
            }
            continue
        }
        when {
            c == '/' && next == '/' -> {
                while (i < text.length && text[i] != '\n') { emit(text[i], ScanKind.COMMENT); i++ }
            }
            c == '/' && next == '*' -> {
                var depth = 0
                while (i < text.length) {
                    if (text.startsWith("/*", i)) { depth++; emit('/', ScanKind.COMMENT); emit('*', ScanKind.COMMENT); i += 2; continue }
                    if (text.startsWith("*/", i)) { depth--; emit('*', ScanKind.COMMENT); emit('/', ScanKind.COMMENT); i += 2; if (depth == 0) break; continue }
                    emit(text[i], ScanKind.COMMENT); i++
                }
            }
            text.startsWith("\"\"\"", i) -> { repeat(3) { emit(text[i + it], ScanKind.LITERAL) }; i += 3; strings.addLast(ScanStringFrame(raw = true)) }
            c == '"' -> { emit(c, ScanKind.LITERAL); i++; strings.addLast(ScanStringFrame(raw = false)) }
            c == '\'' -> {
                emit(c, ScanKind.LITERAL); i++
                while (i < text.length && text[i] != '\'' && text[i] != '\n') {
                    if (text[i] == '\\' && i + 1 < text.length) { emit(text[i], ScanKind.LITERAL); i++ }
                    emit(text[i], ScanKind.LITERAL); i++
                }
                if (i < text.length && text[i] == '\'') { emit('\'', ScanKind.LITERAL); i++ }
            }
            top != null && c == '{' -> { top.braces++; emit(c, ScanKind.CODE); i++ }
            top != null && c == '}' -> {
                if (top.braces == 0) { top.inTemplate = false; emit(c, ScanKind.LITERAL) } else { top.braces--; emit(c, ScanKind.CODE) }
                i++
            }
            else -> { emit(c, ScanKind.CODE); i++ }
        }
    }
    return KotlinSourceScan(code.toString(), comments.toString())
}

private enum class ScanKind { CODE, COMMENT, LITERAL }

private class ScanStringFrame(val raw: Boolean) {
    var inTemplate = false
    var braces = 0
}
