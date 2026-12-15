package com.pafoid.skate.engine.render.shader

import com.pafoid.skate.engine.render.rhi.gles.GlslToGles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * GL ES 3.0 guarantees only 224 fragment uniform vectors (GL_MAX_FRAGMENT_UNIFORM_VECTORS); SwiftShader, the Android
 * emulator's GPU, offers 261 and refused to link the default shader when it needed more. Uniform blocks do not count.
 * GL-free: counts the expanded fragment stage of each variant as the GL backend and the GL ES backend compile it.
 */
class FragmentUniformBudgetTest {

    private fun src(name: String) = javaClass.getResourceAsStream("/shaders/$name")!!.readBytes().toString(Charsets.UTF_8).replace("\r", "")

    private fun fragment(name: String, defines: Set<String>): String {
        val raw = src(name)
        return ShaderPreprocessor.process(raw.substring(raw.indexOf("#type fragment") + "#type fragment".length), defines, name) { src(it) }
    }

    private fun backends(glsl: String) = mapOf(
        "GL" to glsl,
        "GL ES 3.2" to GlslToGles.translate(glsl),
        "GL ES 3.0" to GlslToGles.translate(glsl, glslVersion = GlslToGles.VERSION_300),
    )

    private val variants = listOf(
        emptySet(), setOf("WIND"), setOf("INSTANCED"), setOf("INSTANCED", "WIND"), setOf("INSTANCED", "IMPOSTOR"),
        setOf("INSTANCED", "IMPOSTOR", "WIND"), setOf("SKINNED"),
    )

    @TestFactory
    fun defaultShader_FitsTheGlEs30FragmentUniformBudget_OnEveryBackend() = variants.flatMap { defines ->
        backends(fragment("shader_3d_default.glsl", defines)).map { (backend, glsl) ->
            DynamicTest.dynamicTest("$backend $defines") {
                val vectors = UniformVectors.count(glsl)
                assertTrue(vectors <= GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS, "$vectors fragment uniform vectors on $backend $defines")
            }
        }
    }

    @TestFactory
    fun litShaders_FitTheGlEs30FragmentUniformBudget() = listOf("terrain.glsl", "water.glsl").flatMap { name ->
        backends(fragment(name, emptySet())).map { (backend, glsl) ->
            DynamicTest.dynamicTest("$name $backend") {
                val vectors = UniformVectors.count(glsl)
                assertTrue(vectors <= GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS, "$vectors fragment uniform vectors in $name on $backend")
            }
        }
    }

    @Test
    fun shadowMatrices_AreInAUniformBlock_NotTheDefaultBlock() {
        val glsl = fragment("shader_3d_default.glsl", emptySet())
        assertTrue(Regex("""uniform\s+ShadowBlock\s*\{[^}]*uCascadeMatrices[^}]*uLocalShadowMatrices[^}]*\}""").containsMatchIn(glsl))
        val defaultBlock = UniformVectors.defaultBlockUniforms(glsl).map { it.name }
        assertTrue("uCascadeMatrices" !in defaultBlock && "uLocalShadowMatrices" !in defaultBlock, defaultBlock.toString())
    }

    @Test
    fun count_MatricesTakeOneVectorPerColumn_ArraysOnePerElement_SamplersAndBlocksNone() {
        val glsl = """
            |#version 330 core
            |#define N 3
            |uniform mat4 a[2];     // 8
            |uniform mat3 b;        // 3
            |uniform vec3 c, d[N];  // 1 + 3
            |uniform float e;       /* 1 */
            |uniform sampler2D s;
            |layout(std140) uniform Block { mat4 m[18]; };
            |#ifdef OFF
            |uniform mat4 hidden[50];
            |#else
            |uniform int f[N];      // 3
            |#endif
            |#ifndef OFF
            |uniform bool g;        // 1
            |#endif
            |#if defined(OFF) || defined(ALSO_OFF)
            |uniform mat4 hidden2[50];
            |#elif !defined(OFF) && defined(N)
            |uniform vec2 h;        // 1
            |#else
            |uniform mat4 hidden3[50];
            |#endif
            |void main() {}
            |""".trimMargin()
        assertEquals(8 + 3 + 1 + 3 + 1 + 3 + 1 + 1, UniformVectors.count(glsl))
    }

    @Test
    fun count_BeforeTheFix_WouldHaveFailed() {
        val glsl = "#version 330 core\nuniform mat4 uLocalShadowMatrices[18];\nuniform mat4 uCascadeMatrices[4];\nuniform vec4 pad[137];\n"
        assertTrue(UniformVectors.count(glsl) > GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS)
    }

    private companion object {
        const val GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS = 224
    }
}

/**
 * An upper bound on the uniform vectors a stage's default block needs: every matrix column and every array element
 * takes a whole vec4, as GLSL ES 1.00 appendix A packing does at worst. Evaluates `#ifdef`, `#ifndef`, `#else`,
 * `#endif` and integer `#define`s, which the engine's preprocessor leaves to the driver.
 */
internal object UniformVectors {
    data class Uniform(val type: String, val name: String, val elements: Int)

    private val ROWS = mapOf(
        "mat2" to 2, "mat3" to 3, "mat4" to 4, "mat2x2" to 2, "mat3x3" to 3, "mat4x4" to 4,
        "mat2x3" to 2, "mat2x4" to 2, "mat3x2" to 3, "mat3x4" to 3, "mat4x2" to 4, "mat4x3" to 4,
    )
    private val DECLARATION = Regex("""^\s*uniform\s+(?:(?:highp|mediump|lowp)\s+)?(\w+)\s+([^;{]+);""", RegexOption.MULTILINE)
    private val DECLARATOR = Regex("""^(\w+)\s*(?:\[\s*(\w+)\s*\])?$""")

    fun count(glsl: String): Int = defaultBlockUniforms(glsl).sumOf { (ROWS[it.type] ?: 1) * it.elements }

    fun defaultBlockUniforms(glsl: String): List<Uniform> {
        val defines = HashMap<String, String>()
        val active = activeSource(stripComments(glsl), defines)
        return DECLARATION.findAll(active).flatMap { m ->
            val type = m.groupValues[1]
            if (type.contains("sampler")) return@flatMap emptySequence()
            m.groupValues[2].split(',').asSequence().map { declarator ->
                val d = DECLARATOR.matchEntire(declarator.trim()) ?: error("unparsed uniform declarator '$declarator'")
                val size = d.groupValues[2]
                val elements = when {
                    size.isEmpty() -> 1
                    else -> (size.toIntOrNull() ?: defines[size]?.trim()?.toIntOrNull()) ?: error("unknown array size $size")
                }
                Uniform(type, d.groupValues[1], elements)
            }
        }.toList()
    }

    private fun stripComments(glsl: String) =
        glsl.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), " ").replace(Regex("""//[^\n]*"""), "")

    private class Branch(val parentTaken: Boolean, var taken: Boolean, var anyTaken: Boolean)

    private fun activeSource(glsl: String, defines: MutableMap<String, String>): String {
        val stack = ArrayList<Branch>()
        val out = StringBuilder()
        fun open(cond: Boolean) {
            val parent = stack.lastOrNull()?.let { it.parentTaken && it.taken } ?: true
            stack += Branch(parent, cond, cond)
        }
        for (line in glsl.lines()) {
            val t = line.trim()
            when {
                t.startsWith("#ifdef") -> open(t.removePrefix("#ifdef").trim() in defines)
                t.startsWith("#ifndef") -> open(t.removePrefix("#ifndef").trim() !in defines)
                t.startsWith("#if") -> open(evaluate(t.removePrefix("#if"), defines))
                t.startsWith("#elif") -> stack.last().let { b ->
                    b.taken = !b.anyTaken && evaluate(t.removePrefix("#elif"), defines)
                    b.anyTaken = b.anyTaken || b.taken
                }
                t.startsWith("#else") -> stack.last().let { b -> b.taken = !b.anyTaken; b.anyTaken = true }
                t.startsWith("#endif") -> stack.removeAt(stack.lastIndex)
                !(stack.lastOrNull()?.let { it.parentTaken && it.taken } ?: true) -> {}
                t.startsWith("#define") -> {
                    val parts = t.removePrefix("#define").trim().split(Regex("""\s+"""), limit = 2)
                    defines[parts[0]] = parts.getOrElse(1) { "" }
                }
                else -> out.append(line).append('\n')
            }
        }
        return out.toString()
    }

    private val DEFINED = Regex("""^(!?)\s*defined\s*\(?\s*(\w+)\s*\)?$""")

    /** `defined(A)`, `!defined(A)`, joined by `&&` and `||` (no parentheses around groups). */
    private fun evaluate(expression: String, defines: Map<String, String>): Boolean =
        expression.split("||").any { group ->
            group.split("&&").all { term ->
                val m = DEFINED.matchEntire(term.trim()) ?: error("unsupported #if expression: $expression")
                (m.groupValues[2] in defines) != (m.groupValues[1] == "!")
            }
        }
}
