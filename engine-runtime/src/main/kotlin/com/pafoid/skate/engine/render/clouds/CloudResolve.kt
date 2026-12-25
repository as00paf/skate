package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.renderer.ScreenQuad
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f

/** Adds one march to a [CloudHistory] (`cloud_resolve.glsl`). */
internal class CloudResolve(
    private val shader: () -> Shader?,
    private val quad: ScreenQuad,
    device: () -> RhiDevice,
) {
    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN, device)
    private var program: Shader? = null
    private var pipeline: RhiPipeline? = null
    private val vec = Vector2f()

    /** Call before [upload] and [draw] each frame; false while the shader cannot be used. */
    fun ready(): Boolean {
        program = shader()
        pipeline = program?.let { pipelines.get(it, quad.get().layout) }
        return pipeline != null
    }

    /** Sets what every cloud shader shares through [shared]. */
    fun upload(shared: (Shader) -> Unit) {
        val program = program ?: return
        program.start()
        shared(program)
    }

    /** Draws [CloudHistory.next] from its layer and the marched [sample], both seen as in [now]. */
    fun draw(
        cmd: RhiCommandList, history: CloudHistory, now: CloudFrame, sample: RhiRenderTarget, depth: RhiTexture?,
    ) {
        val program = program ?: return
        val pipeline = pipeline ?: return
        cmd.beginPass(history.next)
        program.start()
        uploadHistory(program, history, now)
        program.uploadInt(LAYER, LAYER_UNIT)
        program.uploadInt(LAYER_INFO, LAYER_INFO_UNIT)
        program.uploadInt(HISTORY, HISTORY_UNIT)
        program.uploadInt(HISTORY_INFO, HISTORY_INFO_UNIT)
        program.uploadInt(Uniforms.SCENE_DEPTH, DEPTH_UNIT)
        cmd.setTexture(LAYER_UNIT, sample.colorTexture(0))
        cmd.setTexture(LAYER_INFO_UNIT, sample.colorTexture(1))
        cmd.setTexture(HISTORY_UNIT, history.layer.colorTexture(0))
        cmd.setTexture(HISTORY_INFO_UNIT, history.layer.colorTexture(1))
        cmd.setTexture(DEPTH_UNIT, depth)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(quad.get())
        cmd.draw(ScreenQuad.VERTICES)
        program.stop()
        cmd.endPass()
    }

    private fun uploadHistory(program: Shader, history: CloudHistory, now: CloudFrame) {
        program.uploadVec2f(SCENE_TEXEL, vec.set(0.5f / history.next.width, 0.5f / history.next.height))
        val march = history.marches
        program.uploadVec2f(PHASE, vec.set(CloudJitter.x(march).toFloat(), CloudJitter.y(march).toFloat()))
        val previous = if (history.valid) history.frame else now
        program.uploadMat4f(PREVIOUS_VIEW_PROJ, previous.viewProjection)
        program.uploadVec2f(DRIFT, vec.set(now.wind).sub(previous.wind))
        program.uploadInt(HISTORY_VALID, if (history.valid) 1 else 0)
    }

    fun close() = pipelines.close()
}

private const val LAYER_UNIT = 0
private const val LAYER_INFO_UNIT = 1
private const val HISTORY_UNIT = 2
private const val HISTORY_INFO_UNIT = 3
private const val DEPTH_UNIT = 4
private const val SCENE_TEXEL = "uSceneTexel"
private const val LAYER = "uCloudLayer"
private const val LAYER_INFO = "uCloudInfo"
private const val HISTORY = "uHistory"
private const val HISTORY_INFO = "uHistoryInfo"
private const val PHASE = "uPhase"
private const val DRIFT = "uDrift"
private const val PREVIOUS_VIEW_PROJ = "uPreviousViewProj"
private const val HISTORY_VALID = "uHistoryValid"
