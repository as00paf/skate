package com.pafoid.skate.editor.scripting

enum class TokenKind { PLAIN, KEYWORD, STRING, COMMENT, NUMBER, ANNOTATION }

data class Token(val start: Int, val end: Int, val kind: TokenKind)

/** Languages the Script Editor highlights; picked from the file extension (SCR-09). */
enum class ScriptLanguage {
    KOTLIN, GLSL;

    companion object {
        private val glslExtensions = setOf("glsl", "vert", "frag", "vs", "fs", "geom", "comp")

        fun of(file: java.io.File): ScriptLanguage = if (file.extension.lowercase() in glslExtensions) GLSL else KOTLIN
    }
}

/** Minimal Kotlin and GLSL lexer for highlighting. Tokens are per line; block comments and raw strings carry state across lines. */
object ScriptSyntax {
    val KEYWORDS: Set<String> = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is",
        "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "val", "var",
        "when", "while", "import", "override", "private", "public", "internal", "const", "lateinit", "by", "catch",
        "finally", "data", "enum", "sealed", "open", "abstract", "companion", "init", "it",
    )

    val GLSL_KEYWORDS: Set<String> = setOf(
        "attribute", "break", "const", "continue", "discard", "do", "else", "false", "flat", "for", "highp", "if", "in",
        "inout", "layout", "lowp", "mediump", "noperspective", "out", "precision", "return", "smooth", "struct",
        "true", "uniform", "varying", "while", "void", "bool", "int", "uint", "float", "double", "vec2", "vec3",
        "vec4", "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4", "bvec2", "bvec3", "bvec4", "mat2", "mat3",
        "mat4", "sampler2D", "sampler3D", "samplerCube", "sampler2DArray", "sampler2DShadow",
    )

    private enum class State { NONE, BLOCK_COMMENT, RAW_STRING }

    /** Tokenizes [text] and returns the tokens of each line, with offsets relative to that line. */
    fun tokenize(text: String, language: ScriptLanguage = ScriptLanguage.KOTLIN): List<List<Token>> {
        val glsl = language == ScriptLanguage.GLSL
        val keywords = if (glsl) GLSL_KEYWORDS else KEYWORDS
        var state = State.NONE
        return text.split('\n').map { raw ->
            val line = raw.removeSuffix("\r")
            val tokens = ArrayList<Token>()
            var i = 0
            fun add(start: Int, end: Int, kind: TokenKind) {
                if (end > start) tokens.add(Token(start, end, kind))
            }
            while (i < line.length) {
                when (state) {
                    State.BLOCK_COMMENT -> {
                        val close = line.indexOf("*/", i)
                        if (close < 0) { add(i, line.length, TokenKind.COMMENT); i = line.length }
                        else { add(i, close + 2, TokenKind.COMMENT); i = close + 2; state = State.NONE }
                    }
                    State.RAW_STRING -> {
                        val close = line.indexOf("\"\"\"", i)
                        if (close < 0) { add(i, line.length, TokenKind.STRING); i = line.length }
                        else { add(i, close + 3, TokenKind.STRING); i = close + 3; state = State.NONE }
                    }
                    State.NONE -> {
                        val c = line[i]
                        when {
                            line.startsWith("//", i) -> { add(i, line.length, TokenKind.COMMENT); i = line.length }
                            line.startsWith("/*", i) -> {
                                val close = line.indexOf("*/", i + 2)
                                if (close < 0) { add(i, line.length, TokenKind.COMMENT); i = line.length; state = State.BLOCK_COMMENT }
                                else { add(i, close + 2, TokenKind.COMMENT); i = close + 2 }
                            }
                            line.startsWith("\"\"\"", i) -> {
                                val close = line.indexOf("\"\"\"", i + 3)
                                if (close < 0) { add(i, line.length, TokenKind.STRING); i = line.length; state = State.RAW_STRING }
                                else { add(i, close + 3, TokenKind.STRING); i = close + 3 }
                            }
                            glsl && c == '#' -> { add(i, line.length, TokenKind.ANNOTATION); i = line.length }
                            !glsl && (c == '"' || c == '\'') -> {
                                var j = i + 1
                                while (j < line.length && line[j] != c) j += if (line[j] == '\\') 2 else 1
                                val end = minOf(j + 1, line.length)
                                add(i, end, TokenKind.STRING); i = end
                            }
                            c.isDigit() -> {
                                var j = i
                                while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '.' || line[j] == '_')) j++
                                add(i, j, TokenKind.NUMBER); i = j
                            }
                            c == '@' -> {
                                var j = i + 1
                                while (j < line.length && line[j].isLetterOrDigit()) j++
                                add(i, j, TokenKind.ANNOTATION); i = j
                            }
                            c.isLetter() || c == '_' -> {
                                var j = i
                                while (j < line.length && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                                if (line.substring(i, j) in keywords) add(i, j, TokenKind.KEYWORD)
                                i = j
                            }
                            else -> i++
                        }
                    }
                }
            }
            tokens
        }
    }
}
