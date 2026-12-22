package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.graph.RenderLabelKeys

interface RenderPass {
    val name: String get() = this::class.simpleName ?: "UnknownPass"

    val displayName: String get() = name
    val description: String get() = ""
    val labelKey: String get() = RenderLabelKeys.passLabelKey(name)
    val descriptionKey: String get() = RenderLabelKeys.passDescriptionKey(name)

    /** See [com.pafoid.skate.engine.render.graph.RenderResourceIds]. */
    val inputs: Set<String> get() = emptySet()

    /**
     * The part of [inputs] that may have no writer in the graph (the shadow maps, on a device without them). Any other
     * input without a writer fails [com.pafoid.skate.engine.render.graph.RenderGraph.validate].
     */
    val optionalInputs: Set<String> get() = emptySet()

    /**
     * May be empty. Writing a resource without reading it replaces its content: a pass that draws on top of a target
     * lists it in [inputs] too.
     */
    val outputs: Set<String> get() = emptySet()

    /** So most frames have no timing. */
    val onDemand: Boolean get() = false

    /** An on-demand pass is false on idle frames. */
    val ranThisFrame: Boolean get() = isEnabled

    val canDisable: Boolean get() = true
    var executionTimeNs: Long

    /** Timer queries, a few frames late; -1 when unknown or disabled. */
    var gpuTimeNs: Long
    var isEnabled: Boolean

    fun prepare() {}
    fun execute(scene: Scene) {}
    fun cleanup() {}

    fun executeWithTiming(scene: Scene) {
        val start = System.nanoTime()
        try {
            if (isEnabled) {
                execute(scene)
            }
        } finally {
            executionTimeNs = System.nanoTime() - start
        }
    }

    fun toggleEnable() {
        if (canDisable) {
            isEnabled = !isEnabled
        }
    }
}
