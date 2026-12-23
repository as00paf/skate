package com.pafoid.skate.engine.render.shader

import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.engine.render.rhi.gles.GlslToGles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File

/**
 * GL ES 3.0 guarantees 256 vertex and 224 fragment uniform vectors. Legacy SwiftShader, the Android emulator's GPU
 * (GL ES 3.0, 256 and 261), also counts every uniform block member against them: it refused the default shader with
 * 94 plain fragment vectors because LightBlock and ShadowBlock added 344 (probed on its libGLESv2: a 300-vec4 block
 * alone fails). So on GL ES 3.0 a stage's plain uniforms plus every block it declares must fit; on GL and GL ES 3.2
 * blocks have their own budget (16 KB each). GL-free: counts each engine shader stage and variant as the backend
 * compiles it, so [GlslToGles.ES30_LIMITS] is applied.
 */
class UniformBudgetTest {

    private fun src(name: String) = javaClass.getResourceAsStream("/shaders/$name")!!.readBytes().toString(Charsets.UTF_8).replace("\r", "")

    private fun stage(name: String, type: String, defines: Set<String>): String {
        val raw = src(name)
        val starts = Regex("""#type\s+(\w+)""").findAll(raw).map { it.groupValues[1] to it.range }.toList()
        val i = starts.indexOfFirst { it.first == type }
        val body = raw.substring(starts[i].second.last + 1, starts.getOrNull(i + 1)?.second?.first ?: raw.length)
        return ShaderPreprocessor.process(body, defines, name) { src(it) }
    }

    /** Every engine shader with stages, from the repo's assets (the classpath copy has no listing). */
    private val shaders: List<String> = File("assets/Shaders").listFiles { f -> f.name.endsWith(".glsl") }!!
        .filter { it.readText().contains("#type vertex") }.map { it.name }.sorted()

    /** Every combination of the `#ifdef` names the shader itself tests. */
    private fun variants(name: String): List<Set<String>> {
        val names = Regex("""#ifdef\s+(\w+)|defined\s*\(\s*(\w+)\s*\)""").findAll(src(name))
            .map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }.toSortedSet().toList()
        return (0 until (1 shl names.size)).map { bits -> names.filterIndexed { i, _ -> bits and (1 shl i) != 0 }.toSet() }
    }

    private class Case(val shader: String, val stage: String, val defines: Set<String>, val glsl: String)

    private fun cases(translate: (String, String) -> String) = shaders.flatMap { name ->
        variants(name).flatMap { d -> listOf("vertex", "fragment").map { s -> Case(name, s, d, translate(stage(name, s, d), s)) } }
    }

    private fun budget(stage: String) = if (stage == "vertex") GL_ES_30_MIN_VERTEX_UNIFORM_VECTORS else GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS

    @TestFactory
    fun everyStage_OnGlEs30_FitsItsUniformVectors_BlocksIncluded() = cases { glsl, stage ->
        val depthClamp = if (stage == "vertex") ShaderStage.VERTEX else ShaderStage.FRAGMENT
        GlslToGles.translate(glsl, depthClamp, GlslToGles.VERSION_300)
    }.map { c ->
        DynamicTest.dynamicTest("${c.shader} ${c.stage} ${c.defines}") {
            val vectors = UniformVectors.count(c.glsl, blocks = true)
            assertTrue(vectors <= budget(c.stage), "$vectors uniform vectors (blocks included) in ${c.shader} ${c.stage} ${c.defines}")
        }
    }

    @TestFactory
    fun everyStage_OnGlAndGlEs32_FitsItsDefaultBlock_AndEachBlockFits16Kb() =
        listOf("GL" to { s: String, _: String -> s }, "GL ES 3.2" to { s: String, _: String -> GlslToGles.translate(s) }).flatMap { (backend, translate) ->
            cases(translate).map { c ->
                DynamicTest.dynamicTest("$backend ${c.shader} ${c.stage} ${c.defines}") {
                    val vectors = UniformVectors.count(c.glsl)
                    assertTrue(vectors <= budget(c.stage), "$vectors default-block vectors in ${c.shader} ${c.stage} on $backend")
                    for ((block, size) in UniformVectors.blocks(c.glsl)) {
                        assertTrue(size <= MIN_UNIFORM_BLOCK_VECTORS, "$block takes $size vectors in ${c.shader} ${c.stage} on $backend")
                    }
                }
            }
        }

    @Test
    fun defaultShader_KeepsItsDesktopArraySizes_OutsideGlEs30() {
        val glsl = stage("shader_3d_default.glsl", "fragment", emptySet())
        assertEquals(mapOf("ShadowBlock" to 88, "LightBlock" to 256), UniformVectors.blocks(glsl))
        val es30 = UniformVectors.blocks(GlslToGles.translate(glsl, glslVersion = GlslToGles.VERSION_300))
        assertEquals(4 * GlslToGles.ES30_LIMITS.getValue("MAX_LIGHTS"), es30["LightBlock"])
    }

    @Test
    fun shadowMatrices_AreInAUniformBlock_NotTheDefaultBlock() {
        val glsl = stage("shader_3d_default.glsl", "fragment", emptySet())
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
        assertEquals(8 + 3 + 1 + 3 + 1 + 3 + 1 + 1 + 72, UniformVectors.count(glsl, blocks = true))
    }

    @Test
    fun blocks_CountStructMembers_ConstSizes_AndSkipInactiveBlocks() {
        val glsl = """
            |#version 300 es
            |const int BONES = 10;
            |#define LIGHTS 4
            |struct Light { vec4 a; vec4 b; vec3 c; float d; };
            |layout(std140) uniform LightBlock { Light uLights[LIGHTS]; };
            |layout(std140) uniform SkinBlock {
            |    mat4 joints[BONES];
            |};
            |uniform Named { vec4 x; mat3 y; } named;
            |#ifdef OFF
            |layout(std140) uniform Hidden { vec4 h[100]; };
            |#endif
            |void main() {}
            |""".trimMargin()
        assertEquals(mapOf("LightBlock" to 16, "SkinBlock" to 40, "Named" to 4), UniformVectors.blocks(glsl))
    }

    @Test
    fun count_TheCiFailure_WouldHaveFailed() {
        // shader_3d_default before this fix, on SwiftShader: 94 plain vectors, LightBlock 64 lights, ShadowBlock 22 mat4
        val glsl = "#version 300 es\nstruct Light { vec4 a; vec4 b; vec4 c; vec4 d; };\nuniform vec4 plain[94];\n" +
            "layout(std140) uniform LightBlock { Light uLights[64]; };\nlayout(std140) uniform ShadowBlock { mat4 m[22]; };\n"
        assertEquals(94, UniformVectors.count(glsl))
        assertEquals(438, UniformVectors.count(glsl, blocks = true))
    }

    private companion object {
        const val GL_ES_30_MIN_VERTEX_UNIFORM_VECTORS = 256
        const val GL_ES_30_MIN_FRAGMENT_UNIFORM_VECTORS = 224
        /** GL_MAX_UNIFORM_BLOCK_SIZE is at least 16 KB on GL 3.3 and GL ES 3.x. */
        const val MIN_UNIFORM_BLOCK_VECTORS = 16384 / 16
    }
}

/**
 * An upper bound on the uniform vectors a stage needs: every matrix column, array element and struct member takes a
 * whole vec4, as GLSL ES 1.00 appendix A packing does at worst (and std140 for arrays). Evaluates `#ifdef`, `#ifndef`,
 * `#if`/`#elif` on `defined()`, `#else`, `#endif`, integer `#define`s and `const int`s, which the engine's
 * preprocessor leaves to the driver.
 */
internal object UniformVectors {
    data class Uniform(val type: String, val name: String, val elements: Int)

    private val ROWS = mapOf(
        "mat2" to 2, "mat3" to 3, "mat4" to 4, "mat2x2" to 2, "mat3x3" to 3, "mat4x4" to 4,
        "mat2x3" to 2, "mat2x4" to 2, "mat3x2" to 3, "mat3x4" to 3, "mat4x2" to 4, "mat4x3" to 4,
    )
    private val DECLARATION = Regex("""^\s*uniform\s+(?:(?:highp|mediump|lowp)\s+)?(\w+)\s+([^;{]+);""", RegexOption.MULTILINE)
    private val DECLARATOR = Regex("""^(\w+)\s*(?:\[\s*(\w+)\s*\])?$""")
    private val CONST_INT = Regex("""\bconst\s+int\s+(\w+)\s*=\s*(\d+)\s*;""")
    private val STRUCT = Regex("""\bstruct\s+(\w+)\s*\{([^}]*)\}""")
    private val BLOCK = Regex("""(?:layout\s*\([^)]*\)\s*)?\buniform\s+(\w+)\s*\{([^}]*)\}""")
    private val MEMBER = Regex("""^\s*(?:(?:highp|mediump|lowp|layout\s*\([^)]*\))\s+)*(\w+)\s+(.+)$""", RegexOption.DOT_MATCHES_ALL)

    /** Default-block vectors, plus every uniform block's when [blocks] (GL ES 3.0 on legacy SwiftShader). */
    fun count(glsl: String, blocks: Boolean = false): Int =
        defaultBlockUniforms(glsl).sumOf { (ROWS[it.type] ?: 1) * it.elements } + if (blocks) blocks(glsl).values.sum() else 0

    fun defaultBlockUniforms(glsl: String): List<Uniform> {
        val defines = HashMap<String, String>()
        val active = activeSource(stripComments(glsl), defines)
        return DECLARATION.findAll(active).flatMap { m ->
            val type = m.groupValues[1]
            if (type.contains("sampler")) return@flatMap emptySequence()
            declarators(m.groupValues[2], defines).map { (name, n) -> Uniform(type, name, n) }
        }.toList()
    }

    /** Vectors per active uniform block, by block name. */
    fun blocks(glsl: String): Map<String, Int> {
        val defines = HashMap<String, String>()
        val active = activeSource(stripComments(glsl), defines)
        val structs = HashMap<String, Int>()
        for (m in STRUCT.findAll(active)) structs[m.groupValues[1]] = members(m.groupValues[2], structs, defines)
        return BLOCK.findAll(active).associate { m -> m.groupValues[1] to members(m.groupValues[2], structs, defines) }
    }

    private fun members(body: String, structs: Map<String, Int>, defines: Map<String, String>): Int =
        body.split(';').filter { it.isNotBlank() }.sumOf { member ->
            val m = MEMBER.matchEntire(member.trim()) ?: error("unparsed member '$member'")
            val type = m.groupValues[1]
            val size = ROWS[type] ?: structs[type] ?: 1
            declarators(m.groupValues[2], defines).sumOf { (_, n) -> size * n }
        }

    private fun declarators(list: String, defines: Map<String, String>) = list.split(',').asSequence().map { declarator ->
        val d = DECLARATOR.matchEntire(declarator.trim()) ?: error("unparsed uniform declarator '$declarator'")
        val size = d.groupValues[2]
        val elements = when {
            size.isEmpty() -> 1
            else -> (size.toIntOrNull() ?: defines[size]?.trim()?.toIntOrNull()) ?: error("unknown array size $size")
        }
        d.groupValues[1] to elements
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
                else -> {
                    CONST_INT.find(line)?.let { defines[it.groupValues[1]] = it.groupValues[2] }
                    out.append(line).append('\n')
                }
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
