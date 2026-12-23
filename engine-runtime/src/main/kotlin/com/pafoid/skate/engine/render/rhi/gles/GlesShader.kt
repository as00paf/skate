package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.ShaderStage
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlProgramBuilder
import com.pafoid.skate.engine.render.rhi.glcommon.GlUniformWriter

/**
 * Throws [ShaderCompileError] after deleting what it created. [restore] relinks and replays the uniforms and block
 * bindings, so set-once values (sampler units) survive a context loss.
 */
internal class GlesShader(private val device: GlesDevice, override val desc: ShaderDesc) : RhiShader, GlesObject {
    private val api get() = device.api
    private val version = if (device.features.es32) GlslToGles.VERSION else GlslToGles.VERSION_300

    /** The program stands in for EXT_depth_clamp, at the cost of early depth tests ([clampInShader]). */
    var clampsInShader = false
        private set

    val params = GlUniformWriter(device.api, device.programs, build())

    /** The linked program: [params] holds the only copy of the name, so [restore] updates both at once. */
    val program: Int get() = params.program
    private val blocks = LinkedHashMap<String, Int>()
    private var closed = false

    /**
     * Relinks once with the depth clamp in the shader. Only programs that a clamping pipeline draws with pay for it:
     * a fragment stage that writes depth turns off early depth tests.
     */
    fun clampInShader() {
        if (clampsInShader) return
        clampsInShader = true
        if (device.isContextLost) return
        val old = program
        relink()
        api.deleteProgram(old)
    }

    override fun parameters(): ShaderParams = params

    override fun bindUniformBlock(blockName: String, binding: Int): Boolean {
        if (blocks[blockName] == binding) return true
        val index = api.getUniformBlockIndex(program, blockName)
        if (index == Gl.INVALID_INDEX) return false
        api.uniformBlockBinding(program, index, binding)
        blocks[blockName] = binding
        return true
    }

    /** The old name stays until [restore] relinks: nothing reads it while the context is lost, and [close] skips it. */
    override fun lose() = Unit

    override fun restore() = relink()

    private fun relink() {
        val program = build()
        for ((name, binding) in blocks) {
            api.uniformBlockBinding(program, api.getUniformBlockIndex(program, name), binding)
        }
        params.relink(program)
    }

    override fun close() {
        if (closed) return
        closed = true
        device.unregister(this)
        if (device.isContextLost) return
        device.programs.forget(program)
        api.deleteProgram(program)
    }

    private fun build(): Int = GlProgramBuilder.build(
        api,
        GlslToGles.translate(desc.vertexSource, ShaderStage.VERTEX.takeIf { clampsInShader }, version),
        GlslToGles.translate(desc.fragmentSource, ShaderStage.FRAGMENT.takeIf { clampsInShader }, version),
    )
}
