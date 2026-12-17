package com.pafoid.skate.engine.render.rhi.glcommon

/**
 * The context's current program, so a uniform upload knows whether its program is bound. Every bind goes through
 * [use]; [invalidate] after code outside the RHI (ImGui) may have bound another one.
 */
internal class GlProgramTracker(private val api: GlApi) {
    private var current = UNKNOWN

    fun use(program: Int) {
        if (program == current) return
        api.useProgram(program)
        current = program
    }

    fun invalidate() {
        current = UNKNOWN
    }

    /** GL unbinds a deleted program only when it is not in use, and may reuse its name. */
    fun forget(program: Int) {
        if (program == current) current = UNKNOWN
    }

    private companion object {
        const val UNKNOWN = -1
    }
}
