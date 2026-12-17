package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.ShaderParams
import com.pafoid.skate.engine.render.rhi.glcommon.Gl
import com.pafoid.skate.engine.render.rhi.glcommon.GlProgramBuilder
import com.pafoid.skate.engine.render.rhi.glcommon.GlUniformWriter

/** Throws [ShaderCompileError] after deleting what it created. */
internal class GlShader(device: OpenGlDevice, override val desc: ShaderDesc) : RhiShader {
    private val api = device.api
    private val programs = device.programs
    val program: Int = GlProgramBuilder.build(api, desc.vertexSource, desc.fragmentSource)
    private val params = GlUniformWriter(api, programs, program)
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

    override fun close() {
        if (closed) return
        closed = true
        programs.forget(program)
        api.deleteProgram(program)
    }
}
