package com.pafoid.skate.engine.render.rhi.opengl

import com.pafoid.skate.engine.render.rhi.PipelineDesc
import com.pafoid.skate.engine.render.rhi.RhiPipeline
import com.pafoid.skate.engine.render.rhi.glcommon.GlEnums

/** A program plus a [GlStateCache] target; nothing to create or free. */
internal class GlPipeline(override val desc: PipelineDesc) : RhiPipeline {
    val program: Int = (desc.shader as GlShader).program
    val mode: Int = GlEnums.topology(desc.state.topology)

    override fun close() {}
}
