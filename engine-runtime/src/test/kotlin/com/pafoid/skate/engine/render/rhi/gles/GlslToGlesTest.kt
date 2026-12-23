package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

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
    fun Translate_PutsTheVersionOnTheFirstLine_AndDeclaresPrecision() {
        val out = GlslToGles.translate(vertex).lines()
        assertEquals(GlslToGles.VERSION, out[0])
        assertFalse(out.contains("// header comment"))
        assertTrue("precision highp float;" in out)
        assertTrue("precision highp sampler2DArray;" in out)
        assertTrue("precision highp sampler2DShadow;" in out)
        assertFalse(out.any { it.contains("330") })
    }

    @Test
    fun Translate_AStageStartingWithABlankLine_StartsWithTheVersion() {
        val out = GlslToGles.translate("\n#version 330 core\nvoid main() {}\n").lines()
        assertEquals(GlslToGles.VERSION, out[0])
        assertEquals("#line 3", out.first { it.startsWith("#line") })
    }

    @Test
    fun Translate_ForGlEs30_IndexesSamplerArraysWithConstants_WithoutMovingLines() {
        val fragment = "#version 330 core\nuniform sampler2D uTextures[3]; // slots\nin vec2 uv;\nout vec4 c;\n" +
            "void main() { int id = 1; c = texture(uTextures[id], uv) + texture( uTextures [id + 1] , uv); }\n"
        val es30 = GlslToGles.translate(fragment, glslVersion = GlslToGles.VERSION_300).lines()
        assertTrue(es30.contains("uniform sampler2D uTextures[3]; // slots"))
        val main = es30.first { it.startsWith("void main()") }
        assertEquals(
            "void main() { int id = 1; c = (int(id) == 0 ? texture(uTextures[0], uv) : int(id) == 1 ? " +
                "texture(uTextures[1], uv) : texture(uTextures[2], uv)) + (int(id + 1) == 0 ? texture(uTextures[0] , uv) : " +
                "int(id + 1) == 1 ? texture(uTextures[1] , uv) : texture(uTextures[2] , uv)); }",
            main,
        )
        assertEquals(es30.size, GlslToGles.translate(fragment).lines().size, "the rewrite moves no line")
        assertTrue(GlslToGles.translate(fragment).contains("texture(uTextures[id], uv)"), "3.20 indexes dynamically as written")
    }

    private fun es30Main(declaration: String, body: String): String {
        val out = GlslToGles.translate("#version 330 core\n$declaration\nvoid main() {\n$body\n}\n", glslVersion = GlslToGles.VERSION_300)
        return out.lines().dropWhile { !it.startsWith("void main()") }.drop(1).first()
    }

    @Test
    fun Translate_ForGlEs30_ExpandsEveryCallForm_KeepingItsArguments() {
        val forms = listOf(
            "texture(t[i], uv, 1.5)",
            "textureLod(t[i], uv, 2.0)",
            "textureGrad(t[i], uv, dx, dy)",
            "textureOffset(t[i], uv, ivec2(1, 0))",
            "texelFetch(t[i], ivec2(gl_FragCoord.xy), 0)",
            "textureSize(t[i], 0)",
        )
        for (form in forms) {
            val fn = form.substringBefore('(')
            val args = form.substringAfter("t[i]").removeSuffix(")")
            assertEquals(
                "x = (int(i) == 0 ? $fn(t[0]$args) : $fn(t[1]$args));",
                es30Main("uniform sampler2D t[2];", "x = $form;"),
                form,
            )
        }
    }

    @Test
    fun Translate_ForGlEs30_ExpandsArraysOfEverySamplerType() {
        for (type in listOf("highp sampler2DArray", "samplerCube", "sampler2DShadow", "isampler2D", "usampler2DArray", "sampler3D")) {
            assertEquals(
                "x = (int(i) == 0 ? texture(t[0], p) : texture(t[1], p));",
                es30Main("uniform $type t[2];", "x = texture(t[i], p);"),
                type,
            )
        }
    }

    @Test
    fun Translate_ForGlEs30_LeavesLiteralIndicesAndCommentsAlone() {
        assertEquals(
            "x = texture(t[1], uv) + texture(t[ 0u ], uv); // texture(t[i], uv) /* t */",
            es30Main("uniform sampler2D t[2];", "x = texture(t[1], uv) + texture(t[ 0u ], uv); // texture(t[i], uv) /* t */"),
        )
    }

    @Test
    fun Translate_ForGlEs30_ExpandsNestedCalls() {
        assertEquals(
            "x = (int(i) == 0 ? texture(t[0], (int(j) == 0 ? texture(t[0], uv) : texture(t[1], uv)).xy) : " +
                "texture(t[1], (int(j) == 0 ? texture(t[0], uv) : texture(t[1], uv)).xy));",
            es30Main("uniform sampler2D t[2];", "x = texture(t[i], texture(t[j], uv).xy);"),
        )
    }

    @Test
    fun Translate_ForGlEs30_JoinsACallSpanningLines_WithoutMovingLaterLines() {
        val fragment = "#version 330 core\nuniform sampler2D t[2];\nvoid main() {\nx = texture(t[i],\n  uv);\ny = 1;\n}\n"
        val es30 = GlslToGles.translate(fragment, glslVersion = GlslToGles.VERSION_300).lines()
        val x = es30.indexOfFirst { it.startsWith("x = ") }
        assertEquals("x = (int(i) == 0 ? texture(t[0],   uv) : texture(t[1],   uv))", es30[x])
        assertEquals(";", es30[x + 1])
        assertEquals("y = 1;", es30[x + 2])
        assertEquals(es30.size, GlslToGles.translate(fragment).lines().size)
    }

    private fun es30Failure(body: String): String {
        val fragment = "#version 330 core\nuniform sampler2D t[2];\nvoid main() {\n$body\n}\n"
        return assertThrows<IllegalArgumentException> {
            GlslToGles.translate(fragment, glslVersion = GlslToGles.VERSION_300)
        }.message.orFail()
    }

    @Test
    fun Translate_ForGlEs30_RejectsAnArrayPassedWhole_WithTheSourceLine() {
        val message = es30Failure("x = sampleAll(t, uv);")
        assertTrue(message.startsWith("GLSL line 4: sampler array 't' is used without an index"), message)
        assertTrue(message.contains("GLSL ES 3.00 (GL ES 3.0) indexes sampler arrays with constant expressions only"), message)
    }

    @Test
    fun Translate_ForGlEs30_RejectsAnIndexOutsideACallsFirstArgument() {
        assertTrue(es30Failure("x = f(uv, t[i]);").contains("indexed with 'i' outside the first argument of a call"))
        assertTrue(es30Failure("x = (t[i]);").contains("inside parentheses that are not a call"))
    }

    @Test
    fun Translate_ForGlEs30_RejectsAnIndexWithASideEffect() {
        assertTrue(es30Failure("x = texture(t[i++], uv);").contains("side effect ('i++')"))
    }

    @Test
    fun Translate_ForGlEs32_KeepsDynamicIndicesAndAcceptsEveryUse() {
        val fragment = "#version 330 core\nuniform sampler2D t[2];\nvoid main() {\nx = sampleAll(t, uv) + f(uv, t[i]);\n}\n"
        assertTrue(GlslToGles.translate(fragment).contains("x = sampleAll(t, uv) + f(uv, t[i]);"))
    }

    @Test
    fun Translate_ForGlEs30_Writes300Es() {
        val out = GlslToGles.translate("#version 330 core\nvoid main() {}\n", glslVersion = GlslToGles.VERSION_300).lines()
        assertEquals(GlslToGles.VERSION_300, out[0])
        assertTrue(out.contains("precision highp sampler2DArray;"))
    }

    @Test
    fun Translate_KeepsTheOriginalLineNumbersAfterTheInsertedLines() {
        val out = GlslToGles.translate(vertex).lines()
        val directive = out.indexOfFirst { it.startsWith("#line") }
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
    fun Translate_DepthClamp_TakesThePlanesOutOfTheClipping_AndWritesTheDepthPerFragment() {
        val out = GlslToGles.translate(vertex, ShaderStage.VERTEX)
        assertTrue(out.contains("uniform int ${GlslToGles.DEPTH_CLAMP_UNIFORM};"))
        assertTrue(out.contains("void skate_main() {"))
        assertEquals(1, Regex("""\bvoid\s+main\s*\(""").findAll(out).count())
        assertTrue(out.trimEnd().endsWith("if (${GlslToGles.DEPTH_CLAMP_UNIFORM} != 0) gl_Position.z = 0.0;\n}"))
        val varying = "highp vec2 skate_ClipDepth;"
        assertTrue(out.contains("out $varying"))

        val fragment = GlslToGles.translate("#version 330 core\nvoid main() {}\n", ShaderStage.FRAGMENT)
        assertTrue(fragment.contains("in $varying"))
        assertTrue(fragment.contains("uniform vec2 ${GlslToGles.DEPTH_OFFSET_UNIFORM};"))
        assertTrue(fragment.contains("gl_FragDepth = clamp(depth + offset, 0.0, 1.0);"))
        assertFalse(GlslToGles.translate(vertex).contains(GlslToGles.DEPTH_CLAMP_UNIFORM))
    }

    @Test
    fun Translate_RejectsSourcesWithoutVersion_AndDepthClampWithoutMain() {
        assertThrows<IllegalArgumentException> { GlslToGles.translate("void main() {}") }
        assertThrows<IllegalArgumentException> {
            GlslToGles.translate("#version 330 core\nvoid f() {}\n", ShaderStage.FRAGMENT)
        }
    }

    @Test
    fun Translate_DepthClamp_WrapsWhicheverMainTheVariantCompiles() {
        val source = "#version 330 core\n#ifdef A\nvoid main() {}\n#else\nvoid main() {}\n#endif\n"
        val out = GlslToGles.translate(source, ShaderStage.FRAGMENT)
        assertEquals(2, Regex("""void skate_main\(\) \{}""").findAll(out).count())
        assertEquals(1, Regex("""void main\(\)""").findAll(out).count())
    }

    @Test
    fun Translate_ForGlEs30_LowersTheLimitedArraySizes_LineForLine() {
        val fragment = "#version 330 core\n#define MAX_LIGHTS 64\n  #define MAX_BONES 100 // joints\n#define MAX_LOCAL_SHADOW_LAYERS 4\n" +
            "#define MAX_CASCADES 4\nvoid main() {}\n"
        val es30 = GlslToGles.translate(fragment, glslVersion = GlslToGles.VERSION_300).lines()
        assertTrue("#define MAX_LIGHTS ${GlslToGles.ES30_LIMITS.getValue("MAX_LIGHTS")}" in es30, es30.toString())
        assertTrue("  #define MAX_BONES ${GlslToGles.ES30_LIMITS.getValue("MAX_BONES")} // joints" in es30, es30.toString())
        assertTrue("#define MAX_LOCAL_SHADOW_LAYERS 4" in es30, "already under its limit: never raised")
        assertTrue("#define MAX_CASCADES 4" in es30, "not limited")
        val es32 = GlslToGles.translate(fragment)
        assertTrue("#define MAX_LIGHTS 64" in es32 && "#define MAX_BONES 100" in es32)
        assertEquals(GlslToGles.translate(fragment).lines().size, es30.size)
    }

    @Test
    fun Es30Limits_KeepTheLimitedShadersUnderTheirDesktopSizes() {
        assertTrue(GlslToGles.ES30_LIMITS.getValue("MAX_LIGHTS") < 64)
        assertTrue(GlslToGles.ES30_LIMITS.getValue("MAX_LOCAL_SHADOW_LAYERS") < 18)
        assertTrue(GlslToGles.ES30_LIMITS.getValue("MAX_BONES") < 100)
    }
}
