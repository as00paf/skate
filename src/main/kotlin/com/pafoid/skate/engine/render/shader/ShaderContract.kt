package com.pafoid.skate.engine.render.shader

/**
 * The `// @skate-contract <n>` header of an engine shader, bumped whenever its contract with Kotlin changes (uniform
 * names, [ShaderFeature] defines, UBO layouts). A project override written for an older contract would render wrong, so
 * the engine shader is used instead.
 */
object ShaderContract {
    private val header = Regex("""^\s*//\s*@skate-contract\s+(\d+)\s*$""", RegexOption.MULTILINE)

    fun of(source: String): Int? = header.find(source)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Always when the engine declares no contract; otherwise the override must declare the same or a newer one (no
     * header counts as 0).
     */
    fun compatible(override: String, engine: String): Boolean {
        val required = of(engine) ?: return true
        return (of(override) ?: 0) >= required
    }
}
