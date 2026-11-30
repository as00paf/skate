package com.pafoid.skate.editor.scripting

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class GlslEditingTest {
    private fun kinds(line: String) =
        ScriptSyntax.tokenize(line, ScriptLanguage.GLSL)[0].map { line.substring(it.start, it.end) to it.kind }

    @Test
    fun ScriptLanguage_PicksGlslFromShaderExtensions() {
        assertEquals(ScriptLanguage.GLSL, ScriptLanguage.of(File("Assets/Shaders/Water.GLSL")))
        assertEquals(ScriptLanguage.GLSL, ScriptLanguage.of(File("a.frag")))
        assertEquals(ScriptLanguage.KOTLIN, ScriptLanguage.of(File("Enemy.kts")))
    }

    @Test
    fun ScriptSyntax_HighlightsGlslKeywordsDirectivesAndComments() {
        val tokens = kinds("uniform vec3 color; // tint")
        assertTrue("uniform" to TokenKind.KEYWORD in tokens)
        assertTrue("vec3" to TokenKind.KEYWORD in tokens)
        assertTrue("// tint" to TokenKind.COMMENT in tokens)
        assertEquals(listOf("#version 330 core" to TokenKind.ANNOTATION), kinds("#version 330 core"))
    }

    @Test
    fun ScriptSyntax_GlslHasNoKotlinKeywordsOrCharLiterals() {
        assertFalse(kinds("val x").any { it.second == TokenKind.KEYWORD })
        assertFalse(kinds("a ' b").any { it.second == TokenKind.STRING })
    }

    @Test
    fun ScriptDocument_ShadersAreNotCompiled() {
        assertFalse(ScriptDocument(File("x.glsl"), "").isCompiled)
        assertTrue(ScriptDocument(File("x.kts"), "").isCompiled)
    }
}
