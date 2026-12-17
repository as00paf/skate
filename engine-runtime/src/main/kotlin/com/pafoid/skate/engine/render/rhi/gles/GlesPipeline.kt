package com.pafoid.skate.engine.render.rhi.gles

import com.pafoid.skate.engine.render.rhi.PipelineDesc
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.glcommon.GlEnums

internal class GlesPipeline(override val desc: PipelineDesc) : RhiPipeline {
    val shader: GlesShader = desc.shader as GlesShader
    val mode: Int = GlEnums.topology(desc.state.topology)

    override fun close() {}
}
