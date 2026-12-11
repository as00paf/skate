package com.pafoid.skate.engine.render.shader

/**
 * Each maps to a `#define` of the same name. PICKING: a colour shader that writes entity ids instead; INSTANCED: the
 * model matrix comes from the per-instance stream; DEPTH_ONLY: a colour shader's shadow-caster form.
 */
enum class ShaderFeature { SKINNED, SHADOWED, FOG, ALPHA_TEST, SDF, WIND, PICKING, INSTANCED, DEPTH_ONLY, IMPOSTOR, OCEAN }

class ShaderPreprocessException(message: String) : RuntimeException(message)

/** Defines are a canonical (sorted) set. */
data class ShaderVariantKey(val path: String, val defines: Set<String>) {
    /** Independent of the order defines were added: `path?A&B`. */
    val id: String = if (defines.isEmpty()) path else "$path?${defines.sorted().joinToString("&")}"

    companion object {
        fun of(path: String, features: Collection<ShaderFeature>) =
            ShaderVariantKey(path, features.mapTo(sortedSetOf()) { it.name })
    }
}

/** [id] identifies it for dependencies and `#pragma once`. */
data class ResolvedSource(val id: String, val text: String)

/** 1-based [line]. */
data class SourceLine(val id: String, val line: Int) {
    override fun toString() = "${id.substringAfterLast('/').substringAfterLast(':')}:$line"
}

/**
 * [lines] maps each output line back to its file, null for lines the preprocessor injected (`#define`s). [dependencies]
 * lists every file id read.
 */
class ProcessedSource(val text: String, val lines: List<SourceLine?>, val dependencies: Set<String>) {
    /** 1-based; null when out of range or injected. */
    fun locate(line: Int): SourceLine? = lines.getOrNull(line - 1)
}

object ShaderPreprocessor {
    private val includeRegex = Regex("""^\s*#include\s+"([^"]+)"\s*$""")
    private const val MAX_DEPTH = 16

    /**
     * Each file is included at most once per call, like `#pragma once`; [defines] go right after the `#version` line,
     * which GLSL requires first. Names containing `..` are rejected.
     */
    fun process(source: String, defines: Set<String>, origin: String, resolve: (String) -> String?): String =
        process(source, defines, origin, firstLine = 1) { name, _ -> resolve(name)?.let { ResolvedSource(name, it) } }.text

    /**
     * Includes resolve relative to their **includer**: [resolve] gets the include name and the includer's id. The
     * once-only set, the cycle check and [ProcessedSource.dependencies] use the resolved ids, so `fog.glsl` included
     * from two folders is two files, and one file reached by two names is included once. [firstLine] is where [source]
     * starts in its file (a stage of a `#type` file starts mid-file).
     */
    fun process(
        source: String, defines: Set<String>, origin: String, firstLine: Int = 1,
        resolve: (name: String, includerId: String) -> ResolvedSource?,
    ): ProcessedSource {
        val included = linkedSetOf(origin)
        val text = ArrayList<String>()
        val lines = ArrayList<SourceLine?>()
        expand(source, origin, firstLine, resolve, included, listOf(origin), text, lines)
        injectDefines(defines, text, lines)
        return ProcessedSource(text.joinToString("\n"), lines, included)
    }

    private fun expand(
        source: String, origin: String, firstLine: Int, resolve: (String, String) -> ResolvedSource?,
        included: MutableSet<String>, stack: List<String>, out: MutableList<String>, map: MutableList<SourceLine?>,
    ) {
        if (stack.size > MAX_DEPTH) throw ShaderPreprocessException("Include depth exceeded in $origin")
        source.lines().forEachIndexed { index, line ->
            val match = includeRegex.matchEntire(line)
            if (match == null) {
                out += line
                map += SourceLine(origin, firstLine + index)
                return@forEachIndexed
            }
            val name = match.groupValues[1]
            if (name.replace('\\', '/').split('/').contains("..")) {
                throw ShaderPreprocessException("Illegal include '$name' in $origin")
            }
            val body = resolve(name, origin) ?: throw ShaderPreprocessException("Include '$name' not found (from $origin)")
            if (body.id in stack) throw ShaderPreprocessException("Circular include: ${(stack + body.id).joinToString(" -> ")}")
            if (!included.add(body.id)) return@forEachIndexed
            expand(body.text, body.id, 1, resolve, included, stack + body.id, out, map)
        }
    }

    private fun injectDefines(defines: Set<String>, text: MutableList<String>, lines: MutableList<SourceLine?>) {
        if (defines.isEmpty()) return
        val block = defines.sorted().map { "#define $it" }
        val at = text.indexOfFirst { it.trimStart().startsWith("#version") } + 1 // 0 when there is no #version
        text.addAll(at, block)
        lines.addAll(at, block.map { null })
    }
}
