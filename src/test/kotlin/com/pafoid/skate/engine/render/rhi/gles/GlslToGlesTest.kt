package com.pafoid.skate.engine.render.rhi.gles

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** AND-2: GLSL 330 core stages rewritten for GLSL ES 3.20. */
class GlslToGlesTest {
    private val vertex = """
        |// header comment
        |#version 330 core
        |#define WIND
        |layout(location = 0) in vec3 aPos;
        |void main() {
        |    gl_Position = vec4(aPos, 1.0);
        |}
        |""".trimMargin()

    @Test
    fun Translate_ReplacesTheVersionAndDeclaresPrecision() {
        val out = GlslToGles.translate(vertex).lines()
        assertEquals("// header comment", out[0])
        assertEquals(GlslToGles.VERSION, out[1])
        assertTrue("precision highp float;" in out)
        assertTrue("precision highp sampler2DArray;" in out)
        assertTrue("precision highp sampler2DShadow;" in out)
        assertFalse(out.any { it.contains("330") })
    }

    @Test
    fun Translate_KeepsTheOriginalLineNumbersAfterTheInsertedLines() {
        val out = GlslToGles.translate(vertex).lines()
        val directive = out.indexOfFirst { it.startsWith("#line") }
        // The line after the directive is the original line 3 (`#define WIND`)
        assertEquals("#line 3", out[directive])
        assertEquals("#define WIND", out[directive + 1])
        assertEquals(vertex.lines().size, out.size - directive - 1 + 2)
    }

    @Test
    fun Translate_MovesExtensionsAboveThePrecisionStatements() {
        val source = "#version 330 core\nuniform float a;\n#extension GL_EXT_foo : enable\nvoid main() {}\n"
        val out = GlslToGles.translate(source).lines()
        assertEquals("#extension GL_EXT_foo : enable", out[1])
        assertTrue(out.indexOfFirst { it.startsWith("precision") } > 1)
        assertEquals("", out[out.indexOf("uniform float a;") + 1], "the old extension line stays as a blank line")
    }

    @Test
    fun Translate_DepthClampFallback_WrapsMainAndClampsWhenTheUniformIsSet() {
        val out = GlslToGles.translate(vertex, depthClampFallback = true)
        assertTrue(out.contains("uniform int ${GlslToGles.DEPTH_CLAMP_UNIFORM};"))
        assertTrue(out.contains("void skate_main() {"))
        assertEquals(1, Regex("""\bvoid\s+main\s*\(""").findAll(out).count())
        assertTrue(out.trimEnd().endsWith("gl_Position.z = clamp(gl_Position.z, -gl_Position.w, gl_Position.w);\n}"))
        assertFalse(GlslToGles.translate(vertex).contains(GlslToGles.DEPTH_CLAMP_UNIFORM))
    }

    @Test
    fun Translate_RejectsSourcesWithoutVersionOrWithSeveralMains() {
        assertThrows<IllegalArgumentException> { GlslToGles.translate("void main() {}") }
        assertThrows<IllegalArgumentException> {
            GlslToGles.translate("#version 330 core\n#ifdef A\nvoid main() {}\n#else\nvoid main() {}\n#endif\n", depthClampFallback = true)
        }
    }
}
