package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.ShaderLimits
import com.pafoid.skate.engine.render.rhi.ShaderStage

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
 * - for a program that stands in for EXT_depth_clamp, `main` is wrapped in both stages: while [DEPTH_CLAMP_UNIFORM] is
 *   non-zero the vertex stage takes the near and far planes out of the clipping, and the fragment stage writes the
 *   clamped depth of its own point. Clamping per vertex instead bends the depth of every triangle that crosses a plane,
 *   and a large shadow caster ends up in its own shadow. A written depth ignores the pipeline's polygon offset, so the
 *   fragment stage adds [DEPTH_OFFSET_UNIFORM] (factor, units) itself.
 */
object GlslToGles {
    const val DEPTH_CLAMP_UNIFORM = "skate_DepthClamp"
    const val DEPTH_OFFSET_UNIFORM = "skate_DepthOffset"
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

    /** [depthClamp]: the stage [source] is, in a program that stands in for EXT_depth_clamp; null in any other. */
    fun translate(source: String, depthClamp: ShaderStage? = null, glslVersion: String = VERSION): String {
        val lines = source.lines()
        val version = lines.indexOfFirst { VERSION_LINE.matches(it) }
        require(version >= 0) { "GLSL source without a #version line" }
        val out = ArrayList<String>(lines.size + PRECISION.size + 8)
        out += glslVersion
        for (i in version + 1 until lines.size) if (EXTENSION_LINE.matches(lines[i])) out += lines[i].trim()
        out += PRECISION
        when (depthClamp) {
            ShaderStage.VERTEX -> out += VERTEX_DECLARATIONS
            ShaderStage.FRAGMENT -> out += FRAGMENT_DECLARATIONS
            else -> Unit
        }
        val lineDirective = out.size
        out += "#line ${version + 2}"
        for (i in version + 1 until lines.size) out += if (EXTENSION_LINE.matches(lines[i])) "" else lines[i]
        var text = out.joinToString("\n")
        if (glslVersion == VERSION_300) {
            text = lowerLimits(text)
            text = SamplerArrays.rewrite(text) { line -> version + 1 + line - lineDirective }
        }
        val main = when (depthClamp) {
            ShaderStage.VERTEX -> VERTEX_MAIN
            ShaderStage.FRAGMENT -> FRAGMENT_MAIN
            else -> return text
        }
        require(MAIN.containsMatchIn(text)) { "The depth clamp needs a main()" }
        return MAIN.replace(text, "void $RENAMED_MAIN()") + main
    }

    /** Line for line, so `#line` numbering holds. */
    private fun lowerLimits(text: String): String = text.lines().joinToString("\n") { line ->
        val m = DEFINE_INT.matchEntire(line) ?: return@joinToString line
        val limit = ES30_LIMITS[m.groupValues[2]] ?: return@joinToString line
        if (m.groupValues[4].toInt() <= limit) line
        else m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + limit + m.groupValues[5]
    }

    private const val CLIP_DEPTH = "skate_ClipDepth"
    private val VERTEX_DECLARATIONS = listOf("uniform int $DEPTH_CLAMP_UNIFORM;", "out highp vec2 $CLIP_DEPTH;")
    private val FRAGMENT_DECLARATIONS = listOf("uniform vec2 $DEPTH_OFFSET_UNIFORM;", "in highp vec2 $CLIP_DEPTH;")

    private val VERTEX_MAIN = """
        |
        |void main() {
        |    $RENAMED_MAIN();
        |    $CLIP_DEPTH = gl_Position.zw;
        |    if ($DEPTH_CLAMP_UNIFORM != 0) gl_Position.z = 0.0;
        |}
        |""".trimMargin()

    /** One offset unit: the step of a 32-bit float depth in the far half of the range, of a 24-bit one everywhere. */
    private const val DEPTH_UNIT = "5.9604645e-8"

    private val FRAGMENT_MAIN = """
        |
        |void main() {
        |    float depth = $CLIP_DEPTH.x / $CLIP_DEPTH.y * 0.5 + 0.5;
        |    float slope = max(abs(dFdx(depth)), abs(dFdy(depth)));
        |    $RENAMED_MAIN();
        |    float offset = $DEPTH_OFFSET_UNIFORM.x * slope + $DEPTH_OFFSET_UNIFORM.y * $DEPTH_UNIT;
        |    gl_FragDepth = clamp(depth + offset, 0.0, 1.0);
        |}
        |""".trimMargin()
}
