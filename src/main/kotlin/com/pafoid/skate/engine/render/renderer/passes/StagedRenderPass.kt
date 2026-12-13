package com.pafoid.skate.engine.render.renderer.passes

/**
 * Stages are indexed in run order and fixed for the pass's lifetime; only enabled flags change. Accessors must not
 * allocate: [com.pafoid.skate.engine.render.graph.RenderGraph.info] polls them every frame.
 */
interface StagedRenderPass {
    val stageCount: Int
    fun stageId(index: Int): String
    fun stageLabelKey(index: Int): String
    fun isStageEnabled(index: Int): Boolean

    /** Not a toggle; false when it cannot be changed. */
    fun setStageEnabled(index: Int, enabled: Boolean): Boolean

    /** False when no stage can run in this renderer, whatever the flags say. */
    val stagesActive: Boolean get() = true
}
