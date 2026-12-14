package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.render.shader.ShaderFeature

/** GL-free text scans of the preprocessed GLSL. */
object MaterialShaders {
    private val uniform = Regex("""^\s*uniform\s+\w+\s+(\w+)""", RegexOption.MULTILINE)

    /** Outside blocks, which is where material uniforms live. */
    fun declaredUniforms(vararg sources: String): Set<String> =
        sources.flatMapTo(HashSet()) { src -> uniform.findAll(src).map { it.groupValues[1] } }

    /** Uniforms the material would set that nothing reads, so the shader probably won't look like the material. */
    fun missingSchemaUniforms(schema: MaterialSchema, declared: Set<String>): List<String> {
        val wanted = schema.params.map { it.uniform } + schema.textures.flatMap { listOfNotNull(it.samplerUniform, it.hasUniform) }
        return wanted.distinct().filterNot { it in declared }
    }

    /**
     * A shader opts in by testing the define (`#ifdef X`, `#ifndef X`, `#if defined(X)`); a draw that needs a feature
     * it doesn't handle uses the schema shader.
     */
    fun handles(source: String, feature: ShaderFeature): Boolean =
        Regex("""#\s*(ifdef|ifndef)\s+${feature.name}\b|defined\s*\(\s*${feature.name}\s*\)""").containsMatchIn(source)
}

/**
 * Each program used by a material gets the frame uniforms (camera, sun, lights, shadows, IBL) once, on its first draw
 * of the frame. Ids are stable 16-bit sort-key shader ids; 0 is the default program.
 */
class FramePrograms<P : Any> {
    private val prepared = HashSet<P>()
    private val ids = HashMap<String, Int>()

    fun beginFrame() = prepared.clear()

    fun firstUse(program: P): Boolean = prepared.add(program)

    /** Null is the default program, 0. Stable for the session. */
    fun idOf(reference: String?): Int {
        if (reference == null) return 0
        return ids.getOrPut(reference) { (ids.size + 1).coerceAtMost(MAX_ID) }
    }
}

private const val MAX_ID = 0xFFFF
