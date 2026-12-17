package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.ShaderParams

/**
 * The [ShaderParams] of one program: uploads only values that changed, binding the program through [programs] first.
 * [relink] moves the values to a rebuilt program, so set-once values (sampler units) survive it.
 */
internal class GlUniformWriter(
    private val api: GlApi,
    private val programs: GlProgramTracker,
    program: Int,
) : ShaderParams {
    var program: Int = program
        private set
    private val cache = UniformCache { api.getUniformLocation(this.program, it) }

    fun use() = programs.use(program)

    override fun set(name: String, value: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 1, value)) return
        use()
        api.uniform1f(slot.location, value)
    }

    override fun set(name: String, value: Int) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, value)) return
        use()
        api.uniform1i(slot.location, value)
    }

    override fun set(name: String, x: Float, y: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 2, x, y)) return
        use()
        api.uniform2f(slot.location, x, y)
    }

    override fun set(name: String, x: Float, y: Float, z: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 3, x, y, z)) return
        use()
        api.uniform3f(slot.location, x, y, z)
    }

    override fun set(name: String, x: Float, y: Float, z: Float, w: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 4, x, y, z, w)) return
        use()
        api.uniform4f(slot.location, x, y, z, w)
    }

    override fun set(name: String, values: IntArray) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, values)) return
        use()
        api.uniform1iv(slot.location, values)
    }

    override fun setMatrix4(name: String, values: FloatArray) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, values)) return
        use()
        api.uniformMatrix4fv(slot.location, values)
    }

    fun relink(program: Int) {
        this.program = program
        use()
        cache.relocate { slot, value ->
            val b = value.bits
            if (!value.isFloat) {
                if (value.count == 1) {
                    api.uniform1i(slot.location, b[0])
                } else {
                    api.uniform1iv(slot.location, b.copyOf(value.count))
                }
            } else {
                when (value.count) {
                    1 -> api.uniform1f(slot.location, f(b, 0))
                    2 -> api.uniform2f(slot.location, f(b, 0), f(b, 1))
                    3 -> api.uniform3f(slot.location, f(b, 0), f(b, 1), f(b, 2))
                    4 -> api.uniform4f(slot.location, f(b, 0), f(b, 1), f(b, 2), f(b, 3))
                    else -> api.uniformMatrix4fv(slot.location, FloatArray(value.count) { f(b, it) })
                }
            }
        }
    }

    private fun f(bits: IntArray, i: Int) = Float.fromBits(bits[i])
}
