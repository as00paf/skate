package com.pafoid.skate.editor.scripting

import com.pafoid.skate.engine.scripting.host.ScriptSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ScriptLanguagesTest {
    private fun kinds(text: String, language: ScriptLanguage) = text.split('\n')
        .zip(ScriptSyntax.tokenize(text, language))
        .map { (line, tokens) -> tokens.map { line.substring(it.start, it.end) to it.kind } }

    private fun check(path: String, text: String): List<Pair<Int?, String>> =
        ScriptChecker { throw it }.check(ScriptSource(path, text)).map { it.line to it.message }

    @Test
    fun Language_FollowsTheExtension() {
        val expected = mapOf(
            "a.kts" to ScriptLanguage.KOTLIN,
            "a.kt" to ScriptLanguage.KOTLIN,
            "a.LUA" to ScriptLanguage.LUA,
            "a.ts" to ScriptLanguage.TYPESCRIPT,
            "a.js" to ScriptLanguage.TYPESCRIPT,
            "a.txt" to ScriptLanguage.PLAIN,
        )
        assertEquals(expected, expected.mapValues { ScriptLanguage.of(File(it.key)) })
        assertFalse(ScriptDocument(File("a.txt"), "").isCompiled)
    }

    @Test
    fun Lua_CommentsStringsAndKeywords_AreItsOwn() {
        val lines = kinds("local val = 1 -- note\n--[[ a\nend ]] end\ns = [==[ x\n]] ]==] // 2", ScriptLanguage.LUA)

        val first = listOf("local" to TokenKind.KEYWORD, "1" to TokenKind.NUMBER, "-- note" to TokenKind.COMMENT)
        assertEquals(first, lines[0])
        assertEquals(listOf("--[[ a" to TokenKind.COMMENT), lines[1])
        assertEquals(listOf("end ]]" to TokenKind.COMMENT, "end" to TokenKind.KEYWORD), lines[2])
        assertEquals(listOf("[==[ x" to TokenKind.STRING), lines[3])
        assertEquals(listOf("]] ]==]" to TokenKind.STRING, "2" to TokenKind.NUMBER), lines[4])
    }

    @Test
    fun TypeScript_TemplateStringsSpanLines() {
        val lines = kinds("const a = `x \\` // y\nfun`; function", ScriptLanguage.TYPESCRIPT)

        assertEquals(listOf("const" to TokenKind.KEYWORD, "`x \\` // y" to TokenKind.STRING), lines[0])
        assertEquals(listOf("fun`" to TokenKind.STRING, "function" to TokenKind.KEYWORD), lines[1])
    }

    @Test
    fun Completion_StaysClosedInALuaComment() {
        assertFalse(CompletionSession.shouldAutoPopup("-- no", 5, 'o', ScriptLanguage.LUA))
        assertTrue(CompletionSession.shouldAutoPopup("a - n", 5, 'n', ScriptLanguage.LUA))
    }

    @Test
    fun Templates_OfLuaAndTypeScript_HaveNoErrors() {
        assertEquals(emptyList<Any>(), listOf("a.lua", "a.ts").flatMap { check(it, ScriptTemplates.template(it)) })
    }

    @Test
    fun Check_ReportsTheErrorsOfTheScriptsOwnLanguage() {
        val lua = "function onUpdate(ctx, dt)\n  local x = 1\nend\n"
        val ts = "export function onUpdate(ctx: any, dt: number) {\n  const x: number = 1;\n}\n"
        assertEquals(emptyList<Any>(), check("a.lua", lua) + check("a.ts", ts))

        val luaError = check("a.lua", lua.replace("x = 1", "= 1")).single()
        assertEquals(2, luaError.first)
        assertTrue("<name>' expected" in luaError.second, luaError.second)
        val tsError = check("a.ts", ts.replace("= 1", "= ")).single()
        assertEquals(2 to "Expression expected.", tsError)
    }
}
