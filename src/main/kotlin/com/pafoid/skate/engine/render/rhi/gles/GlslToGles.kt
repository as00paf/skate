package com.pafoid.skate.engine.render.rhi.gles

/**
 * Rewrites a preprocessed GLSL 330 core stage into GLSL ES 3.20, or 3.00 on a GL ES 3.0 context (the engine's shaders
 * use nothing from 3.10 or 3.20):
 * - the `#version` line comes first: GLSL ES compilers (the Android emulator's) reject even a blank line before it,
 *   and a `#type` stage starts with one;
 * - `#extension` lines move right below the `#version` line (GLSL ES wants them before any declaration);
 * - highp for floats, ints and samplers: ES fragment shaders have no default float precision, most samplers none;
 * - a `#line` directive keeps the driver's error line numbers;
 * - for 3.00, which indexes sampler arrays with constants only, `texture(name[i], uv)` on a `uniform sampler2D name[N]`
 *   calls a helper that switches over the N constant indices (declared on the uniform's line, so lines do not move);
 * - with [depthClampFallback], `main` is wrapped to clamp clip-space depth while [DEPTH_CLAMP_UNIFORM] is non-zero,
 *   standing in for EXT_depth_clamp.
 */
object GlslToGles {
    const val DEPTH_CLAMP_UNIFORM = "skate_DepthClamp"
    const val VERSION = "#version 320 es"
    const val VERSION_300 = "#version 300 es"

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
        out += "#line ${version + 2}"
        for (i in version + 1 until lines.size) out += if (EXTENSION_LINE.matches(lines[i])) "" else lines[i]
        if (glslVersion == VERSION_300) constantSamplerIndices(out)
        val text = out.joinToString("\n")
        if (!depthClampFallback) return text
        require(MAIN.findAll(text).count() == 1) { "Depth clamp fallback needs exactly one main()" }
        return MAIN.replace(text, "void $RENAMED_MAIN()") + DEPTH_CLAMP_MAIN
    }

    private val SAMPLER_ARRAY = Regex("""^\s*uniform\s+(?:(?:lowp|mediump|highp)\s+)?sampler2D\s+(\w+)\s*\[\s*(\d+)\s*]\s*;.*$""")

    private fun constantSamplerIndices(lines: MutableList<String>) {
        val arrays = lines.mapIndexedNotNull { i, line -> SAMPLER_ARRAY.matchEntire(line)?.let { Triple(i, it.groupValues[1], it.groupValues[2].toInt()) } }
        for ((at, name, size) in arrays) {
            val helper = "skate_texture_$name"
            val call = Regex("""\btexture\(\s*$name\s*\[([^\[\]]+)]\s*,""")
            var used = false
            for (i in lines.indices) {
                if (i == at) continue
                val rewritten = call.replace(lines[i]) { m -> used = true; "$helper(int(${m.groupValues[1]})," }
                lines[i] = rewritten
            }
            if (!used) continue
            val cases = (0 until size).joinToString(" ") { "case $it: return texture($name[$it], uv);" }
            val comment = lines[at].indexOf("//").takeIf { it >= 0 } ?: lines[at].length
            lines[at] = lines[at].substring(0, comment) + " vec4 $helper(int i, vec2 uv) { switch (i) { $cases } return vec4(0.0); } " +
                lines[at].substring(comment)
        }
    }

    private val DEPTH_CLAMP_MAIN = """
        |
        |void main() {
        |    $RENAMED_MAIN();
        |    if ($DEPTH_CLAMP_UNIFORM != 0) gl_Position.z = clamp(gl_Position.z, -gl_Position.w, gl_Position.w);
        |}
        |""".trimMargin()
}
