package com.pafoid.skate.engine.render.renderer.passes

/** Used when the device has no shadow maps: keeps the real pass name in the render graph. */
class NoShadowPass : BaseRenderPass() {
    override val name: String = "ShadowPass"
    override val description: String = "Shadows unavailable: no shadow maps on this device"
}
