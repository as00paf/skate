package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst

class SplashRenderer(private val vaoLoader: VAOLoader) {

    private var quad: MeshPart? = null

    fun initialize() {
        if (quad != null) return

        quad = vaoLoader.loadToVAO(
            positions = floatArrayOf(
                -1f, -1f, 0f,
                1f, -1f, 0f,
                1f,  1f, 0f,
                -1f,  1f, 0f
            ),
            textureCoords = floatArrayOf(
                0f, 0f,
                1f, 0f,
                1f, 1f,
                0f, 1f
            ),
            normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
            indices = intArrayOf(0, 1, 2, 2, 3, 0)
        )
    }

    /** [progress] and [alpha] are 0..1. */
    fun render(shader: Shader, texture: Texture, progress: Float, alpha: Float) {
        val q = quad ?: return
        val input = q.input ?: return

        shader.start()
        shader.uploadFloat(ShaderConst.Uniforms.PROGRESS, progress)
        shader.uploadFloat(ShaderConst.Uniforms.ALPHA, alpha)

        val cmd = RhiContext.require().commandList()
        cmd.setTexture(0, texture.rhi)
        shader.uploadInt(ShaderConst.Uniforms.TEXTURE, 0)

        cmd.setPipeline(pipelines.get(shader, input.layout) ?: return)
        cmd.setVertexInput(input)
        cmd.drawIndexed(q.vertexCount)
        shader.stop()
    }

    private val pipelines = PipelineCache(PipelineStates.SPLASH)

    fun destroy() {
        quad?.let {
            vaoLoader.deleteVAO(it.vaoId)
        }
        quad = null
        pipelines.close()
    }
}
