package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PipelineDesc
import com.pafoid.skate.engine.render.rhi.RhiPipeline

/** A pipeline is a program plus a state cache target on GL ES; nothing to create or free. */
internal class GlesPipeline(override val desc: PipelineDesc) : RhiPipeline {
    val shader: GlesShader = desc.shader as GlesShader
    val mode: Int = GlesFormats.topology(desc.state.topology)

    override fun close() {}
}
