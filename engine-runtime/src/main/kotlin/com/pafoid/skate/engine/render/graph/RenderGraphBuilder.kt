package com.pafoid.skate.engine.render.graph

import com.pafoid.skate.engine.render.renderer.passes.RenderPass

class RenderGraphBuilder {
    private val graph = RenderGraph()

    fun addPass(pass: RenderPass): RenderGraphBuilder {
        graph.addPass(pass)
        return this
    }

    /** @throws IllegalStateException when [RenderGraph.validate] finds a problem. */
    fun build(): RenderGraph {
        val problems = graph.validate()
        check(problems.isEmpty()) { "Invalid render graph:\n" + problems.joinToString("\n") { "- $it" } }
        return graph
    }
}
