package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.engine.render.rhi.glcommon.UniformCache

/**
 * A linked GL ES program built from the GLSL 330 sources translated by [GlslToGles]. Throws [ShaderCompileError]
 * (after deleting what it created) when a stage fails. [restore] relinks it and sets the uniforms and block bindings it
 * had, so the renderer's set-once values (sampler units) survive a context loss.
 */
internal class GlesShader(private val device: GlesDevice, override val desc: ShaderDesc) : RhiShader, GlesObject {
    private val api get() = device.api
    private val depthClampFallback = !device.features.depthClamp
    private val vertexSource = GlslToGles.translate(desc.vertexSource, depthClampFallback)
    private val fragmentSource = GlslToGles.translate(desc.fragmentSource)

    var program: Int = build()
        private set
    private val params = GlesShaderParams(device, this)
    private val blocks = LinkedHashMap<String, Int>()
    private var closed = false

    /** Whether the vertex stage clamps depth itself ([GlslToGles.DEPTH_CLAMP_UNIFORM]). */
    val clampsInShader: Boolean get() = depthClampFallback

    override fun parameters(): ShaderParams = params

    internal val glesParams: GlesShaderParams get() = params

    override fun bindUniformBlock(blockName: String, binding: Int): Boolean {
        if (blocks[blockName] == binding) return true
        val index = api.getUniformBlockIndex(program, blockName)
        if (index == Gles.INVALID_INDEX) return false
        api.uniformBlockBinding(program, index, binding)
        blocks[blockName] = binding
        return true
    }

    override fun lose() {
        program = 0
    }

    override fun restore() {
        program = build()
        for ((name, binding) in blocks) api.uniformBlockBinding(program, api.getUniformBlockIndex(program, name), binding)
        params.relink()
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (device.isContextLost) return
        device.programs.forget(program)
        api.deleteProgram(program)
    }

    private fun build(): Int {
        val vertex = compile(Gles.VERTEX_SHADER, vertexSource, ShaderStage.VERTEX)
        val fragment = try {
            compile(Gles.FRAGMENT_SHADER, fragmentSource, ShaderStage.FRAGMENT)
        } catch (e: ShaderCompileError) {
            api.deleteShader(vertex)
            throw e
        }
        val id = api.createProgram()
        api.attachShader(id, vertex)
        api.attachShader(id, fragment)
        api.linkProgram(id)
        // Flagged for deletion: they go with the program
        api.deleteShader(vertex)
        api.deleteShader(fragment)
        if (api.getProgrami(id, Gles.LINK_STATUS) == Gles.FALSE) {
            val log = api.getProgramInfoLog(id)
            api.deleteProgram(id)
            throw ShaderCompileError(ShaderStage.LINK, log)
        }
        return id
    }

    private fun compile(type: Int, source: String, stage: ShaderStage): Int {
        val id = api.createShader(type)
        api.shaderSource(id, source)
        api.compileShader(id)
        if (api.getShaderi(id, Gles.COMPILE_STATUS) == Gles.FALSE) {
            val log = api.getShaderInfoLog(id)
            api.deleteShader(id)
            throw ShaderCompileError(stage, log)
        }
        return id
    }
}

/** Uniform uploads of one program, skipping values it already holds ([UniformCache]). */
internal class GlesShaderParams(private val device: GlesDevice, private val shader: GlesShader) : ShaderParams {
    private val api get() = device.api
    private val cache = UniformCache { api.getUniformLocation(shader.program, it) }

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

    fun use() = device.programs.use(shader.program)

    /** After the program was rebuilt: finds the uniforms again and uploads the values they last had. */
    fun relink() {
        use()
        cache.relocate { slot, value ->
            val b = value.bits
            if (!value.isFloat) {
                if (value.count == 1) api.uniform1i(slot.location, b[0]) else api.uniform1iv(slot.location, b.copyOf(value.count))
            } else when (value.count) {
                1 -> api.uniform1f(slot.location, f(b, 0))
                2 -> api.uniform2f(slot.location, f(b, 0), f(b, 1))
                3 -> api.uniform3f(slot.location, f(b, 0), f(b, 1), f(b, 2))
                4 -> api.uniform4f(slot.location, f(b, 0), f(b, 1), f(b, 2), f(b, 3))
                else -> api.uniformMatrix4fv(slot.location, FloatArray(value.count) { f(b, it) })
            }
        }
    }

    private fun f(bits: IntArray, i: Int) = Float.fromBits(bits[i])
}
