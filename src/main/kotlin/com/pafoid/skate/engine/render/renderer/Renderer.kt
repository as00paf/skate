package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.RenderResources
import com.pafoid.skate.engine.render.cache.GpuResources
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.fog.FogUniforms

class Renderer(
    var renderResources: RenderResources,
    val cameraManager: CameraManager,
    val gpuResources: GpuResources = GpuResources(),
    private val device: () -> RhiDevice = RhiContext::require,
) {
    val frameBuffer: FrameBuffer
        get() = renderResources.frameBuffer

    val renderGraph: RenderGraph
        get() = renderResources.renderGraph

    private var lastScene: Scene? = null

    fun render(scene: Scene) {
        lastScene = scene
        // Reset per-frame draw call counter
        EngineStats.resetDrawCalls()
        EngineStats.resetStateChanges()
        // ImGui changes GL state between frames: the device forgets its cached state, bindings and program.
        device().beginFrame()

        // Execute the render graph - this handles all preparation, execution, and cleanup of passes
        try {
            renderResources.renderGraph.execute(scene)
        } finally {
            // The underwater fog is per frame (SceneFrame.begin): previews and thumbnails drawn later never inherit it
            FogUniforms.underwater = null
        }
    }

    fun readPixel(nx: Float, ny: Float): Int {
        val w = renderResources.frameBuffer.width
        val h = renderResources.frameBuffer.height

        val x = (nx * w).toInt()
        val y = (ny * h).toInt()

        // Clamp coordinates
        val safeX = x.coerceIn(0, w - 1)
        val safeY = y.coerceIn(0, h - 1)

        // The picking pass renders on demand: draw it now if it was not rendered last frame, and keep it fresh
        val picking = renderResources.renderPasses.picking
        if (!picking.isFresh) lastScene?.let { scene ->
            // Called from editor input, possibly after ImGui drew: start from a clean slate like a frame does
            device().beginFrame()
            picking.renderNow(scene)
        }
        picking.requestPick()

        // Invert Y coordinate (screen space to texture space)
        return renderResources.pickingTexture.readPixel(safeX, h - 1 - safeY)
    }

    fun destroy() {
        gpuResources.disposeAll()

        // Destroy shaders
        renderResources.shaders.default.destroy()
        renderResources.shaders.batch.destroy()
        renderResources.shaders.skybox.destroy()
        renderResources.shaders.picking.destroy()
        renderResources.shaders.picking3D.destroy()
        renderResources.shaders.debug.destroy()
        renderResources.shaders.skyDome.destroy()
        renderResources.shaders.shadow.destroy()

        // Destroy renderers
        renderResources.renderers.skybox.destroy()
        renderResources.renderers.skyDome.destroy()
        renderResources.renderers.shadow.destroy()
        renderResources.renderers.debug.destroy()
        renderResources.renderers.skinnedPreview.destroy()
        renderResources.renderPasses.picking.destroy()
        renderResources.renderPasses.geometry.destroy()
        renderResources.renderPasses.water.destroy()
        renderResources.renderPasses.terrain.destroy()
        renderResources.renderPasses.vegetation.destroy()
        renderResources.renderPasses.particles.destroy()
        renderResources.renderPasses.debug.destroy()
        renderResources.renderPasses.selectionOutline.destroy()

        // Destroy framebuffer (includes texture and depth buffer)
        renderResources.frameBuffer.destroy()

        // Destroy picking texture
        renderResources.pickingTexture.destroy()

        // Destroy shadow map
        renderResources.shadowMap?.destroy()
        renderResources.localShadowMap?.destroy()

        // Destroy post processing pass and its shaders
        renderResources.renderPasses.postProcess.destroy()
    }

    fun resize(width: Int, height: Int) {
        renderResources.frameBuffer.resize(width, height)
        renderResources.pickingTexture.resize(width, height)
        renderResources.renderPasses.picking.resize(width, height)
        cameraManager.camera.viewportWidth = renderResources.frameBuffer.width
        cameraManager.camera.viewportHeight = renderResources.frameBuffer.height
    }

    /**
     * Recreates the scene frame buffer with a new MSAA sample count.
     * Returns true when the sample count actually changed (and the target was recreated).
     */
    fun resizeFrameBufferWithMsaa(width: Int, height: Int, msaaSamples: Int): Boolean {
        val changed = renderResources.frameBuffer.setMsaaSamples(msaaSamples)
        if (changed) renderResources.frameBuffer.initialize()
        renderResources.pickingTexture.resize(width, height)
        renderResources.renderPasses.picking.resize(width, height)
        cameraManager.camera.viewportWidth = renderResources.frameBuffer.width
        cameraManager.camera.viewportHeight = renderResources.frameBuffer.height
        return changed
    }
}
