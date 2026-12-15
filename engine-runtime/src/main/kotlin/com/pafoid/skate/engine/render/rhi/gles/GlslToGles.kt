package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.ShaderLimits

/**
 * Rewrites a preprocessed GLSL 330 core stage into GLSL ES 3.20, or 3.00 on a GL ES 3.0 context (the engine's shaders
 * use nothing from 3.10 or 3.20):
 * - the `#version` line comes first: GLSL ES compilers (the Android emulator's) reject even a blank line before it,
 *   and a `#type` stage starts with one;
 * - `#extension` lines move right below the `#version` line (GLSL ES wants them before any declaration);
 * - highp for floats, ints and samplers: ES fragment shaders have no default float precision, most samplers none;
 * - a `#line` directive keeps the driver's error line numbers;
 * - for 3.00, which indexes sampler arrays with constants only, [SamplerArrays] expands each dynamically indexed call
 *   over the array's constant indices, and fails with the source line on a use it cannot expand;
 * - for 3.00, each `#define` named in [ES30_LIMITS] is lowered to its limit;
 * - with [depthClampFallback], `main` is wrapped to clamp clip-space depth while [DEPTH_CLAMP_UNIFORM] is non-zero,
 *   standing in for EXT_depth_clamp.
 */
object GlslToGles {
    const val DEPTH_CLAMP_UNIFORM = "skate_DepthClamp"
    const val VERSION = "#version 320 es"
    const val VERSION_300 = "#version 300 es"

    /**
     * Array sizes a GL ES 3.0 context lowers, by `#define` name. Legacy SwiftShader, the Android emulator's GPU (GL ES 3.0
     * only), counts every uniform block member against GL_MAX_VERTEX/FRAGMENT_UNIFORM_VECTORS (256/261): with 64 lights,
     * 18 local shadow matrices and 100 joints the default shader did not link there. With these a stage fits the 256 vertex and 224 fragment
     * vectors GL ES 3.0 guarantees, blocks included (UniformBudgetTest). [GlesDevice] publishes them as
     * [com.pafoid.skate.engine.render.rhi.RhiCaps.shaderLimits], so the buffers that feed the arrays hold no more.
     */
    val ES30_LIMITS: Map<String, Int> = mapOf(
        ShaderLimits.MAX_LIGHTS to 12,
        ShaderLimits.MAX_LOCAL_SHADOW_LAYERS to 6, // the LOW shadow quality's, which mobile tiers use
        ShaderLimits.MAX_BONES to 56,
    )

    private val DEFINE_INT = Regex("""^(\s*#define\s+)(\w+)(\s+)(\d+)\b(.*)$""")
    private val VERSION_LINE = Regex("""^\s*#version\s+\d+.*$""")
    private val EXTENSION_LINE = Regex("""^\s*#extension\b.*$""")
    private val MAIN = Regex("""\bvoid\s+main\s*\(\s*(void\s*)?\)""")
    private const val RENAMED_MAIN = "skate_main"

    private val PRECISION = listOf(
        "float", "int", "sampler2D", "sampler3D", "samplerCube", "sampler2DArray", "sampler2DShadow", "samplerCubeShadow",
        "sampler2DArrayShadow", "isampler2D", "isampler2DArray", "usampler2D", "usampler2DArray",
    ).map { "precision highp $it;" }

    fun translate(source: String, depthClampFallback: Boolean = false, glslVersion: String = VERSION): String {
        val lines = source.lines()
        val version = lines.indexOfFirst { VERSION_LINE.matches(it) }
        require(version >= 0) { "GLSL source without a #version line" }
        val out = ArrayList<String>(lines.size + PRECISION.size + 8)
        out += glslVersion
        for (i in version + 1 until lines.size) if (EXTENSION_LINE.matches(lines[i])) out += lines[i].trim()
        out += PRECISION
        if (depthClampFallback) out += "uniform int $DEPTH_CLAMP_UNIFORM;"
        val lineDirective = out.size
        out += "#line ${version + 2}"
        for (i in version + 1 until lines.size) out += if (EXTENSION_LINE.matches(lines[i])) "" else lines[i]
        var text = out.joinToString("\n")
        if (glslVersion == VERSION_300) {
            text = lowerLimits(text)
            text = SamplerArrays.rewrite(text) { line -> version + 1 + line - lineDirective }
        }
        if (!depthClampFallback) return text
        require(MAIN.findAll(text).count() == 1) { "Depth clamp fallback needs exactly one main()" }
        return MAIN.replace(text, "void $RENAMED_MAIN()") + DEPTH_CLAMP_MAIN
    }

    /** Line for line, so `#line` numbering holds. */
    private fun lowerLimits(text: String): String = text.lines().joinToString("\n") { line ->
        val m = DEFINE_INT.matchEntire(line) ?: return@joinToString line
        val limit = ES30_LIMITS[m.groupValues[2]] ?: return@joinToString line
        if (m.groupValues[4].toInt() <= limit) line
        else m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + limit + m.groupValues[5]
    }

    private val DEPTH_CLAMP_MAIN = """
        |
        |void main() {
        |    $RENAMED_MAIN();
        |    if ($DEPTH_CLAMP_UNIFORM != 0) gl_Position.z = clamp(gl_Position.z, -gl_Position.w, gl_Position.w);
        |}
        |""".trimMargin()
}
