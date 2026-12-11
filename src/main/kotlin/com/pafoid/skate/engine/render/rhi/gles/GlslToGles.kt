package com.pafoid.skate.engine.render.rhi.gles

/**
 * Rewrites a preprocessed GLSL 330 core stage into GLSL ES 3.20:
 * - `#extension` lines move right below `#version 320 es` (GLSL ES wants them before any declaration);
 * - highp for floats, ints and samplers: ES fragment shaders have no default float precision, most samplers none;
 * - a `#line` directive keeps the driver's error line numbers;
 * - with [depthClampFallback], `main` is wrapped to clamp clip-space depth while [DEPTH_CLAMP_UNIFORM] is non-zero,
 *   standing in for EXT_depth_clamp.
 */
object GlslToGles {
    const val DEPTH_CLAMP_UNIFORM = "skate_DepthClamp"
    const val VERSION = "#version 320 es"

    private val VERSION_LINE = Regex("""^\s*#version\s+\d+.*$""")
    private val EXTENSION_LINE = Regex("""^\s*#extension\b.*$""")
    private val MAIN = Regex("""\bvoid\s+main\s*\(\s*(void\s*)?\)""")
    private const val RENAMED_MAIN = "skate_main"

    private val PRECISION = listOf(
        "float", "int", "sampler2D", "sampler3D", "samplerCube", "sampler2DArray", "sampler2DShadow", "samplerCubeShadow",
        "sampler2DArrayShadow", "isampler2D", "isampler2DArray", "usampler2D", "usampler2DArray",
    ).map { "precision highp $it;" }

    fun translate(source: String, depthClampFallback: Boolean = false): String {
        val lines = source.lines()
        val version = lines.indexOfFirst { VERSION_LINE.matches(it) }
        require(version >= 0) { "GLSL source without a #version line" }
        val out = ArrayList<String>(lines.size + PRECISION.size + 8)
        for (i in 0 until version) out += lines[i]
        out += VERSION
        for (i in version + 1 until lines.size) if (EXTENSION_LINE.matches(lines[i])) out += lines[i].trim()
        out += PRECISION
        if (depthClampFallback) out += "uniform int $DEPTH_CLAMP_UNIFORM;"
        out += "#line ${version + 2}"
        for (i in version + 1 until lines.size) out += if (EXTENSION_LINE.matches(lines[i])) "" else lines[i]
        val text = out.joinToString("\n")
        if (!depthClampFallback) return text
        require(MAIN.findAll(text).count() == 1) { "Depth clamp fallback needs exactly one main()" }
        return MAIN.replace(text, "void $RENAMED_MAIN()") + DEPTH_CLAMP_MAIN
    }

    private val DEPTH_CLAMP_MAIN = """
        |
        |void main() {
        |    $RENAMED_MAIN();
        |    if ($DEPTH_CLAMP_UNIFORM != 0) gl_Position.z = clamp(gl_Position.z, -gl_Position.w, gl_Position.w);
        |}
        |""".trimMargin()
}
