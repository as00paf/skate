package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlApi
import com.pafoid.skate.engine.render.rhi.glcommon.UniformCache
/** Deletes what it created before throwing [ShaderCompileError]. */
internal class GlShader(device: OpenGlDevice, override val desc: ShaderDesc) : RhiShader {
    private val api = device.api
    private val programs = device.programs
    private val vertex = compile(Gl.VERTEX_SHADER, desc.vertexSource, ShaderStage.VERTEX)
    private val fragment = compile(Gl.FRAGMENT_SHADER, desc.fragmentSource, ShaderStage.FRAGMENT) {
        api.deleteShader(vertex)
    }
    val program: Int = link()
    private val params = GlShaderParams(api, programs, program)
    private val linkedBlocks = HashSet<String>()
    private var closed = false

    override fun parameters(): ShaderParams = params

    override fun bindUniformBlock(blockName: String, binding: Int): Boolean {
        if (blockName in linkedBlocks) return true
        val index = api.getUniformBlockIndex(program, blockName)
        if (index == Gl.INVALID_INDEX) return false
        api.uniformBlockBinding(program, index, binding)
        linkedBlocks.add(blockName)
        return true
    }

    private fun compile(type: Int, source: String, stage: ShaderStage, cleanup: () -> Unit = {}): Int {
        val id = api.createShader(type)
        api.shaderSource(id, source)
        api.compileShader(id)
        if (api.getShaderi(id, Gl.COMPILE_STATUS) == Gl.FALSE) {
            val log = api.getShaderInfoLog(id)
            api.deleteShader(id)
            cleanup()
            throw ShaderCompileError(stage, log)
        }
        return id
    }

    private fun link(): Int {
        val id = api.createProgram()
        api.attachShader(id, vertex)
        api.attachShader(id, fragment)
        api.linkProgram(id)
        if (api.getProgrami(id, Gl.LINK_STATUS) == Gl.FALSE) {
            val log = api.getProgramInfoLog(id)
            api.deleteProgram(id)
            api.deleteShader(vertex)
            api.deleteShader(fragment)
            throw ShaderCompileError(ShaderStage.LINK, log)
        }
        return id
    }

    override fun close() {
        if (closed) return
        closed = true
        programs.forget(program)
        api.deleteShader(vertex)
        api.deleteShader(fragment)
        api.deleteProgram(program)
    }
}

/**
 * Every bind goes through [use] so an upload knows whether its program is current; [invalidate] after ImGui may have
 * bound another one.
 */
internal class GlPrograms(private val api: GlApi) {
    private var current = UNKNOWN

    fun use(program: Int) {
        if (program == current) return
        api.useProgram(program)
        current = program
    }

    fun invalidate() {
        current = UNKNOWN
    }

    /** GL unbinds a deleted program only when it is not in use. */
    fun forget(program: Int) {
        if (program == current) current = UNKNOWN
    }

    private companion object {
        const val UNKNOWN = -1
    }
}

internal class GlShaderParams(
    private val api: GlApi,
    private val programs: GlPrograms,
    val program: Int,
) : ShaderParams {
    private val cache = UniformCache { api.getUniformLocation(program, it) }

    override fun set(name: String, value: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 1, value)) return
        programs.use(program)
        api.uniform1f(slot.location, value)
    }

    override fun set(name: String, value: Int) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, value)) return
        programs.use(program)
        api.uniform1i(slot.location, value)
    }

    override fun set(name: String, x: Float, y: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 2, x, y)) return
        programs.use(program)
        api.uniform2f(slot.location, x, y)
    }

    override fun set(name: String, x: Float, y: Float, z: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 3, x, y, z)) return
        programs.use(program)
        api.uniform3f(slot.location, x, y, z)
    }

    override fun set(name: String, x: Float, y: Float, z: Float, w: Float) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, 4, x, y, z, w)) return
        programs.use(program)
        api.uniform4f(slot.location, x, y, z, w)
    }

    override fun set(name: String, values: IntArray) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, values)) return
        programs.use(program)
        api.uniform1iv(slot.location, values)
    }

    override fun setMatrix4(name: String, values: FloatArray) {
        val slot = cache.slot(name)
        if (!cache.changed(slot, values)) return
        programs.use(program)
        api.uniformMatrix4fv(slot.location, values)
    }
}
