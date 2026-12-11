package com.pafoid.skate.engine.render.rhi.gles

/** The context's current program, so a uniform upload knows whether its program is bound. */
internal class GlesPrograms(private val api: GlesApi) {
    private var current = UNKNOWN

    fun use(program: Int) {
        if (program == current) return
        api.useProgram(program)
        current = program
    }

    fun invalidate() {
        current = UNKNOWN
    }

    fun forget(program: Int) {
        if (program == current) current = UNKNOWN
    }

    private companion object {
        const val UNKNOWN = -1
    }
}
