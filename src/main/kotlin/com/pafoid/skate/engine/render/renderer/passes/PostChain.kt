package com.pafoid.skate.engine.render.renderer.passes

/**
 * Outputs alternate between two scratch targets, so no effect samples a texture attached to the framebuffer it draws
 * into. Effects never write [Target.SCENE] either: SSAO samples the scene depth, which must stay intact for the debug
 * pass.
 */
object PostChain {
    enum class Target { SCENE, PING, PONG }

    data class Step(val source: Target, val destination: Target)

    fun plan(effectCount: Int): List<Step> = List(effectCount) { i ->
        Step(
            source = if (i == 0) Target.SCENE else scratch(i - 1),
            destination = scratch(i),
        )
    }

    /** The scene itself when no effect runs. */
    fun resultTarget(effectCount: Int): Target = if (effectCount == 0) Target.SCENE else scratch(effectCount - 1)

    private fun scratch(i: Int) = if (i % 2 == 0) Target.PING else Target.PONG
}
