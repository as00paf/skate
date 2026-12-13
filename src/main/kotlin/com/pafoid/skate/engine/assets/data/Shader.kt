package com.pafoid.skate.engine.assets.data

import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiShader
import com.pafoid.skate.engine.render.rhi.ShaderParams
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f

/** Main thread only. The backend skips uploads of values the program already holds. */
class Shader(rhi: RhiShader) {
    var rhi: RhiShader? = rhi
        private set
    private var params: ShaderParams? = rhi.parameters()

    private val matrix = FloatArray(16)

    /** False if the shader lacks [blockName]. */
    fun bindUniformBlock(blockName: String, binding: Int): Boolean = rhi?.bindUniformBlock(blockName, binding) ?: false

    fun start() {
        params?.let { RhiContext.require().commandList().setParams(it) }
    }

    /** The program stays bound until another shader starts (no GL call). */
    fun stop() {}

    fun uploadMat4f(varName: String, mat4f: Matrix4f) {
        val p = started() ?: return
        mat4f.get(matrix)
        p.setMatrix4(varName, matrix)
    }

    fun uploadVec2f(varName: String, vec: Vector2f) {
        started()?.set(varName, vec.x, vec.y)
    }

    fun uploadVec3f(varName: String, vec: Vector3f) {
        started()?.set(varName, vec.x, vec.y, vec.z)
    }

    fun uploadVec4f(varName: String, vec: Vector4f) {
        started()?.set(varName, vec.x, vec.y, vec.z, vec.w)
    }

    fun uploadFloat(varName: String, value: Float) {
        started()?.set(varName, value)
    }

    fun uploadInt(varName: String, value: Int) {
        started()?.set(varName, value)
    }

    fun uploadIntArray(varName: String, array: IntArray) {
        started()?.set(varName, array)
    }

    fun uploadTexture(varName: String, slot: Int) {
        started()?.set(varName, slot)
    }

    fun uploadBoolean(varName: String, value: Boolean) {
        started()?.set(varName, if (value) 1 else 0)
    }

    private fun started(): ShaderParams? {
        start()
        return params
    }

    /** Adopts [fresh]'s program so every holder of this Shader sees it; [fresh] must not be used afterwards. */
    fun replaceWith(fresh: Shader) {
        destroy()
        rhi = fresh.rhi
        params = fresh.params
        fresh.rhi = null
        fresh.params = null
    }

    fun destroy() {
        rhi?.close()
        rhi = null
        params = null
    }
}
