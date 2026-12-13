package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.ecs.Scene

abstract class BaseRenderPass : RenderPass {

    override val displayName: String
        get() = name.replace("Pass", "").replace(Regex("(\\p{Lu})")) { match ->
            " ${match.value}"
        }.trim()

    override val description: String = ""

    override val canDisable: Boolean = true

    override var executionTimeNs: Long = 0

    override var gpuTimeNs: Long = -1

    override var isEnabled: Boolean = true

    final override fun executeWithTiming(scene: Scene) {
        val start = System.nanoTime()
        try {
            if (isEnabled) {
                execute(scene)
            }
        } finally {
            executionTimeNs = System.nanoTime() - start
        }
    }

    /** Only when [canDisable]. */
    final override fun toggleEnable() {
        if (canDisable) {
            isEnabled = !isEnabled
        }
    }
}
