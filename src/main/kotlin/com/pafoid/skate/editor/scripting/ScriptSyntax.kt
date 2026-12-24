package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import java.io.File
import com.pafoid.skate.engine.scripting.host.ScriptLanguage as HostLanguage

enum class TokenKind { PLAIN, KEYWORD, STRING, COMMENT, NUMBER, ANNOTATION }

data class Token(val start: Int, val end: Int, val kind: TokenKind)

class SyntaxBlock(val open: String, val close: String, val kind: TokenKind, val escapes: Boolean = false)

class SyntaxRules(
    val keywords: Set<String>,
    val lineComment: String?,
    val blocks: List<SyntaxBlock>,
    val quotes: String = "\"'",
    val annotations: Boolean = true,
    val directives: Boolean = false,
)

enum class ScriptLanguage(val rules: SyntaxRules, val host: HostLanguage? = null) {
    KOTLIN(
        SyntaxRules(ScriptSyntax.KEYWORDS, "//", listOf(C_COMMENT, SyntaxBlock("\"\"\"", "\"\"\"", TokenKind.STRING))),
        HostLanguage.KOTLIN,
    ),
    TYPESCRIPT(
        SyntaxRules(
            ScriptSyntax.TYPESCRIPT_KEYWORDS,
            "//",
            listOf(C_COMMENT, SyntaxBlock("`", "`", TokenKind.STRING, escapes = true)),
        ),
        HostLanguage.TYPESCRIPT,
    ),
    LUA(
        SyntaxRules(LanguageProfiles.LUA.keywords.toSet(), "--", luaBlocks(), annotations = false),
        HostLanguage.LUA,
    ),
    GLSL(SyntaxRules(ScriptSyntax.GLSL_KEYWORDS, "//", listOf(C_COMMENT), quotes = "", directives = true)),
    PLAIN(SyntaxRules(emptySet(), null, emptyList(), quotes = "", annotations = false)),
    ;

    companion object {
        private val glslExtensions = setOf("glsl", "vert", "frag", "vs", "fs", "geom", "comp")

        fun of(file: File): ScriptLanguage {
            val extension = file.extension.lowercase()
            return when (extension) {
                "kt" -> KOTLIN
                in glslExtensions -> GLSL
                else -> entries.firstOrNull { it.host?.extensions?.contains(extension) == true } ?: PLAIN
            }
        }
    }
}

private val C_COMMENT = SyntaxBlock("/*", "*/", TokenKind.COMMENT)

private const val LUA_BRACKET_LEVELS = 3

private fun luaBlocks(): List<SyntaxBlock> = (0 until LUA_BRACKET_LEVELS).map { "=".repeat(it) }.flatMap { level ->
    listOf(
        SyntaxBlock("--[$level[", "]$level]", TokenKind.COMMENT),
        SyntaxBlock("[$level[", "]$level]", TokenKind.STRING),
    )
}

object ScriptSyntax {
    val KEYWORDS: Set<String> = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is",
        "null", "object", "package", "return", "super", "this", "throw", "true", "try", "typealias", "val", "var",
        "when", "while", "import", "override", "private", "public", "internal", "const", "lateinit", "by", "catch",
        "finally", "data", "enum", "sealed", "open", "abstract", "companion", "init", "it",
    )

    val TYPESCRIPT_KEYWORDS: Set<String> = LanguageProfiles.TYPESCRIPT.keywords.toSet() + setOf(
        "any", "as", "async", "await", "boolean", "case", "catch", "default", "delete", "do", "enum", "extends",
        "finally", "from", "implements", "instanceof", "number", "private", "public", "readonly", "static", "string",
        "super", "switch", "this", "throw", "try", "void", "yield",
    )

    val GLSL_KEYWORDS: Set<String> = setOf(
        "attribute", "break", "const", "continue", "discard", "do", "else", "false", "flat", "for", "highp", "if", "in",
        "inout", "layout", "lowp", "mediump", "noperspective", "out", "precision", "return", "smooth", "struct",
        "true", "uniform", "varying", "while", "void", "bool", "int", "uint", "float", "double", "vec2", "vec3",
        "vec4", "ivec2", "ivec3", "ivec4", "uvec2", "uvec3", "uvec4", "bvec2", "bvec3", "bvec4", "mat2", "mat3",
        "mat4", "sampler2D", "sampler3D", "samplerCube", "sampler2DArray", "sampler2DShadow",
    )

    fun tokenize(text: String, language: ScriptLanguage = ScriptLanguage.KOTLIN): List<List<Token>> {
        val scanner = LineScanner(language.rules)
        return text.split('\n').map { scanner.scan(it.removeSuffix("\r")) }
    }
}

private class LineScanner(private val rules: SyntaxRules) {
    private var open: SyntaxBlock? = null

    fun scan(line: String): List<Token> {
        val tokens = ArrayList<Token>()
        var i = 0
        while (i < line.length) {
            val token = open?.let { inside(it, line, i, i) } ?: next(line, i)
            if (token.kind != TokenKind.PLAIN && token.end > token.start) tokens += token
            i = token.end
        }
        return tokens
    }

    private fun inside(block: SyntaxBlock, line: String, start: Int, from: Int): Token {
        val close = closing(block, line, from)
        open = block.takeIf { close < 0 }
        return Token(start, if (close < 0) line.length else close + block.close.length, block.kind)
    }

    private fun closing(block: SyntaxBlock, line: String, from: Int): Int {
        var i = from
        while (i < line.length) {
            if (line.startsWith(block.close, i)) return i
            i += if (block.escapes && line[i] == '\\') 2 else 1
        }
        return -1
    }

    private fun next(line: String, i: Int): Token {
        val c = line[i]
        val block = rules.blocks.firstOrNull { line.startsWith(it.open, i) }
        val rest = kindOfRest(line, i)
        return when {
            block != null -> inside(block, line, i, i + block.open.length)
            rest != null -> Token(i, line.length, rest)
            c in rules.quotes -> Token(i, endOfString(line, i), TokenKind.STRING)
            c.isDigit() -> Token(i, endOf(line, i) { it.isLetterOrDigit() || it == '.' || it == '_' }, TokenKind.NUMBER)
            rules.annotations && c == '@' -> Token(i, endOf(line, i + 1) { it.isLetterOrDigit() }, TokenKind.ANNOTATION)
            c.isLetter() || c == '_' -> word(line, i)
            else -> Token(i, i + 1, TokenKind.PLAIN)
        }
    }

    private fun kindOfRest(line: String, i: Int): TokenKind? = when {
        rules.lineComment != null && line.startsWith(rules.lineComment, i) -> TokenKind.COMMENT
        rules.directives && line[i] == '#' -> TokenKind.ANNOTATION
        else -> null
    }

    private fun word(line: String, start: Int): Token {
        val end = endOf(line, start) { it.isLetterOrDigit() || it == '_' }
        val isKeyword = line.substring(start, end) in rules.keywords
        return Token(start, end, if (isKeyword) TokenKind.KEYWORD else TokenKind.PLAIN)
    }

    private fun endOfString(line: String, start: Int): Int {
        var i = start + 1
        while (i < line.length && line[i] != line[start]) i += if (line[i] == '\\') 2 else 1
        return minOf(i + 1, line.length)
    }

    private inline fun endOf(line: String, from: Int, part: (Char) -> Boolean): Int {
        var i = from
        while (i < line.length && part(line[i])) i++
        return i
    }
}
