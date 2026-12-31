package com.pafoid.skate.android

import android.opengl.GLES30
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.renderer.passes.ShadowPass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.ShaderDesc
import com.pafoid.skate.engine.render.rhi.gles.GlslToGles
import com.pafoid.skate.engine.render.shadow.ShadowLayerCache

class ShadowDepthSwitch {
    private class Program(val shader: Any, val perPixel: ShaderDesc) {
        val perVertex = perPixel.copy(
            vertexSource = MAIN.replace(perPixel.vertexSource, "void caster_main()") + PER_VERTEX_CLAMP,
        )
    }

    private val programs = ArrayList<Program>()

    val names: List<String> get() = programs.map { it.perPixel.name }

    fun findPrograms() {
        val objects = RhiContext.require().field("objects") as Set<*>
        for (shader in objects.filterNotNull()) {
            if (shader.javaClass.simpleName != "GlesShader" || shader.field("clampsInShader") != true) continue
            if (programs.none { it.shader === shader }) programs += Program(shader, shader.field("desc") as ShaderDesc)
        }
        check(programs.isNotEmpty()) { "no shader clamps its depth: the driver has EXT_depth_clamp" }
        check(names.any { "terrain" !in it }) { "no mesh cast a shadow yet: only $names clamp their depth" }
    }

    fun perPixel(on: Boolean) {
        for (program in programs) relink(program, on)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "GL error after relinking the shadow programs" }
    }

    fun forceRedraw(engine: Engine) {
        (shadowPass(engine).field("cascadeCache") as ShadowLayerCache).invalidateAll()
    }

    fun shadowPass(engine: Engine) = engine.renderer.renderResources.renderPasses.shadow as ShadowPass

    private fun relink(program: Program, perPixel: Boolean) {
        val shader = program.shader
        if (shader.field("clampsInShader") == perPixel) return
        val old = glName(shader)
        shader.setField("desc", if (perPixel) program.perPixel else program.perVertex)
        shader.setField("clampsInShader", perPixel)
        shader.javaClass.getDeclaredMethod("relink").apply { isAccessible = true }.invoke(shader)
        GLES30.glDeleteProgram(old)
        val writesDepth = GLES30.glGetUniformLocation(glName(shader), GlslToGles.DEPTH_CLAMP_UNIFORM) >= 0
        check(writesDepth == perPixel) { "${program.perPixel.name} is not the program asked for" }
    }

    private fun glName(shader: Any) = shader.javaClass.getMethod("getProgram").invoke(shader) as Int

    private fun Any.field(name: String): Any? = declared(name).get(this)

    private fun Any.setField(name: String, value: Any) = declared(name).set(this, value)

    private fun Any.declared(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

    private companion object {
        val MAIN = Regex("""\bvoid\s+main\s*\(\s*(void\s*)?\)""")

        const val PER_VERTEX_CLAMP =
            "\nvoid main() {\n    caster_main();\n" +
                "    gl_Position.z = clamp(gl_Position.z, -gl_Position.w, gl_Position.w);\n}\n"
    }
}
