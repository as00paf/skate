package com.pafoid.skate.engine.render.lighting

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.BufferDesc
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.CascadeSplits
import com.pafoid.skate.engine.render.shadow.LocalShadows
import com.pafoid.skate.engine.render.shadow.ShadowFrame

/**
 * The `ShadowBlock` uniform buffer of `lighting.glsl`: the sun cascade matrices, then the local shadow layer matrices
 * (std140, `mat4` arrays, so 64 bytes each, no padding). Every lit program of a frame shares one buffer, re-uploaded
 * only when the matrices change. GL thread only.
 */
object ShadowMatrixUbo {
    const val BLOCK_NAME = "ShadowBlock"
    const val BINDING = 3
    const val MATRIX_COUNT = CascadeSplits.MAX_CASCADES + LocalShadows.MAX_LAYERS
    const val FLOATS = MATRIX_COUNT * 16
    const val BYTES = FLOATS * 4L

    private var buffer: RhiBuffer? = null
    private val packed = FloatArray(FLOATS)
    private val uploaded = FloatArray(FLOATS)
    private var uploadedValid = false

    /** Cascades at matrix 0, local layers at [CascadeSplits.MAX_CASCADES]; the rest of [out] is left as it was. */
    fun pack(frame: ShadowFrame, cascades: Int, localLayers: Int, out: FloatArray) {
        for (i in 0 until cascades) frame.cascades[i].matrix.get(out, i * 16)
        for (layer in 0 until localLayers) frame.localMatrices[layer].get(out, (CascadeSplits.MAX_CASCADES + layer) * 16)
    }

    /**
     * Binds the block of [shader] to the shared buffer, uploading [frame]'s matrices first if they changed. A null
     * [frame] binds without uploading, so the block is backed even while shadows are off. Without a device (GL-free
     * tests) it does nothing.
     */
    fun bind(shader: Shader, frame: ShadowFrame?, cascades: Int = 0, localLayers: Int = 0) {
        val device = RhiContext.device ?: return
        if (!shader.bindUniformBlock(BLOCK_NAME, BINDING)) return
        val gpu = buffer ?: device.createBuffer(BufferDesc(BufferUsage.UNIFORM, BYTES, BufferUpdate.DYNAMIC)).also {
            buffer = it
            uploadedValid = false
        }
        if (frame != null && (cascades > 0 || localLayers > 0)) {
            pack(frame, cascades, localLayers, packed)
            if (!uploadedValid || !packed.contentEquals(uploaded)) {
                gpu.update(0L, packed)
                packed.copyInto(uploaded)
                uploadedValid = true
                EngineStats.shadowMatrixUploads.incrementAndGet()
            }
        }
        device.commandList().setUniformBuffer(BINDING, gpu)
    }

    fun destroy() {
        buffer?.close()
        buffer = null
        uploadedValid = false
        packed.fill(0f)
        uploaded.fill(0f)
    }
}
