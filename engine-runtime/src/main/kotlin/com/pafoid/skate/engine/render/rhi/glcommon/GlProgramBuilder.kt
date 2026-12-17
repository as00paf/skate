package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.ShaderCompileError
import com.pafoid.skate.engine.render.rhi.ShaderStage

/** Compiles and links a program; deletes everything it created before throwing [ShaderCompileError]. */
internal object GlProgramBuilder {
    fun build(api: GlApi, vertexSource: String, fragmentSource: String): Int {
        val vertex = compile(api, Gl.VERTEX_SHADER, vertexSource, ShaderStage.VERTEX)
        val fragment = try {
            compile(api, Gl.FRAGMENT_SHADER, fragmentSource, ShaderStage.FRAGMENT)
        } catch (e: ShaderCompileError) {
            api.deleteShader(vertex)
            throw e
        }
        val program = api.createProgram()
        api.attachShader(program, vertex)
        api.attachShader(program, fragment)
        api.linkProgram(program)
        // Attached shaders are only flagged for deletion: they go with the program
        api.deleteShader(vertex)
        api.deleteShader(fragment)
        if (api.getProgrami(program, Gl.LINK_STATUS) == Gl.FALSE) {
            val log = api.getProgramInfoLog(program)
            api.deleteProgram(program)
            throw ShaderCompileError(ShaderStage.LINK, log)
        }
        return program
    }

    private fun compile(api: GlApi, type: Int, source: String, stage: ShaderStage): Int {
        val shader = api.createShader(type)
        api.shaderSource(shader, source)
        api.compileShader(shader)
        if (api.getShaderi(shader, Gl.COMPILE_STATUS) == Gl.FALSE) {
            val log = api.getShaderInfoLog(shader)
            api.deleteShader(shader)
            throw ShaderCompileError(stage, log)
        }
        return shader
    }
}
