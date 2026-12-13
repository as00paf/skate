package com.pafoid.skate.engine.render.rhi.glcommon

/**
 * Skips redundant VAO and per-unit texture binds; GL calls are injected for tests. Call [invalidate] whenever code
 * outside it may have changed bindings (ImGui, a new frame).
 */
internal class BindingCache(
    private val glBindVao: (Int) -> Unit,
    private val glActiveTexture: (Int) -> Unit,
    private val glBindTexture: (kind: Int, id: Int) -> Unit,
    private val onStateChange: () -> Unit = {},
    textureUnits: Int = 16,
    kinds: Int = 3,
) {
    private var vao = UNKNOWN
    private var activeUnit = UNKNOWN
    private val textures = Array(kinds) { IntArray(textureUnits) { UNKNOWN } }

    fun bindVao(id: Int): Boolean {
        if (vao == id) return false
        glBindVao(id)
        vao = id
        onStateChange()
        return true
    }

    /** Returns true when a GL bind was issued. */
    fun bindTexture(unit: Int, id: Int, kind: Int = 0): Boolean {
        val bound = textures[kind]
        val tracked = unit in bound.indices
        if (tracked && bound[unit] == id) return false
        if (activeUnit != unit) {
            glActiveTexture(unit)
            activeUnit = unit
        }
        glBindTexture(kind, id)
        if (tracked) bound[unit] = id
        onStateChange()
        return true
    }

    fun invalidate() {
        vao = UNKNOWN
        activeUnit = UNKNOWN
        textures.forEach { it.fill(UNKNOWN) }
    }

    fun reset() {
        if (vao > 0) glBindVao(0)
        invalidate()
    }
}

private const val UNKNOWN = -1
