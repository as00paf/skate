package com.pafoid.skate.engine.render.rhi.gles

/**
 * Rewrites a preprocessed GLSL 330 core stage into GLSL ES 3.20 (TLG-12 §2):
 *
 * - `#version 330 core` becomes `#version 320 es`; `#extension` lines move right below it (GLSL ES wants them before
 *   any declaration);
 * - high precision for floats, ints and every sampler type: ES fragment shaders have no default float precision and
 *   most sampler types have none in either stage;
 * - a `#line` directive after the inserted lines, so driver errors keep the original line numbers (ShaderErrorLines);
 * - with [depthClampFallback] (vertex stage on a context without EXT_depth_clamp), `main` is renamed and wrapped to
 *   clamp clip-space depth to the view volume when the uniform [DEPTH_CLAMP_UNIFORM] is non-zero: what
 *   `GL_DEPTH_CLAMP` does for shadow casters behind the near plane.
 *
 * Text processing for the engine's shaders, unit-tested; GL-free.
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
