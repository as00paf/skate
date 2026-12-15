package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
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
import com.pafoid.skate.engine.render.vegetation.ImpostorBaker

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
        EngineStats.resetDrawCalls()
        EngineStats.resetStateChanges()
        // ImGui changes GL state between frames.
        device().beginFrame()
        SkinningUbo.beginFrame()

        try {
            renderResources.renderGraph.execute(scene)
        } finally {
            // The underwater fog is per frame: previews and thumbnails drawn later never inherit it
            FogUniforms.underwater = null
        }
    }

    fun readPixel(nx: Float, ny: Float): Int {
        val w = renderResources.frameBuffer.width
        val h = renderResources.frameBuffer.height

        val x = (nx * w).toInt()
        val y = (ny * h).toInt()

        val safeX = x.coerceIn(0, w - 1)
        val safeY = y.coerceIn(0, h - 1)

        // The picking pass renders on demand: draw it now if it was not rendered last frame
        val picking = renderResources.renderPasses.picking
        if (!picking.isFresh) lastScene?.let { scene ->
            // Called from editor input, possibly after ImGui drew: start from a clean slate like a frame does
            device().beginFrame()
            picking.renderNow(scene)
        }
        picking.requestPick()

        return renderResources.pickingTexture.readPixel(safeX, h - 1 - safeY)
    }

    fun destroy() {
        gpuResources.disposeAll()

        renderResources.shaders.default.destroy()
        renderResources.shaders.batch.destroy()
        renderResources.shaders.skybox.destroy()
        renderResources.shaders.picking.destroy()
        renderResources.shaders.picking3D.destroy()
        renderResources.shaders.debug.destroy()
        renderResources.shaders.skyDome.destroy()
        renderResources.shaders.shadow.destroy()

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

        renderResources.frameBuffer.destroy()

        renderResources.pickingTexture.destroy()

        renderResources.shadowMap?.destroy()
        renderResources.localShadowMap?.destroy()

        renderResources.renderPasses.postProcess.destroy()

        // The static baker holds the asset manager and this model renderer
        val baker = FoliageImpostors.baker
        if (baker is ImpostorBaker && baker.bakesWith(renderResources.renderers.model)) FoliageImpostors.baker = null
    }

    fun resize(width: Int, height: Int) {
        renderResources.frameBuffer.resize(width, height)
        renderResources.pickingTexture.resize(width, height)
        renderResources.renderPasses.picking.resize(width, height)
        cameraManager.camera.viewportWidth = renderResources.frameBuffer.width
        cameraManager.camera.viewportHeight = renderResources.frameBuffer.height
    }

    /** True when the sample count actually changed and the target was recreated. */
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
