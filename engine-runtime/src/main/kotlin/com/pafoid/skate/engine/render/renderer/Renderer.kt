package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.RenderResources
import com.pafoid.skate.engine.render.cache.GpuResources
import com.pafoid.skate.engine.render.capture.CaptureCameraRig
import com.pafoid.skate.engine.render.capture.CaptureView
import com.pafoid.skate.engine.render.capture.CapturedFrame
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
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

    /**
     * While set, every frame draws [CaptureView]: its camera, the game UI or not, and no editor overlays. For offscreen
     * captures (the CLI and MCP render host); the scene and the active camera are left as they were.
     * Capture frames are deterministic: vegetation LODs show settled (no wall-clock cross-fade), clouds wait for
     * their textures and use no earlier frame, and streamed terrain uploads ignore the frame's time budget, so the
     * same steps give the same pixels.
     */
    var capture: CaptureView? = null

    private val captureRig = CaptureCameraRig()

    /**
     * Starts with beginFrame because ImGui changes GL state between frames, and clears the underwater fog after it:
     * previews and thumbnails drawn later never inherit it.
     */
    fun render(scene: Scene) {
        lastScene = scene
        EngineStats.resetDrawCalls()
        EngineStats.resetStateChanges()
        device().beginFrame()
        SkinningUbo.beginFrame()

        try {
            val view = capture
            if (view == null) {
                renderResources.renderGraph.execute(scene)
                renderResources.renderers.splash.drawFrame()
            } else {
                renderCapture(scene, view)
            }
        } finally {
            FogUniforms.underwater = null
        }
    }

    /** Ages the debug lines the skipped debug pass did not, or they pile up over a recording. */
    private fun renderCapture(scene: Scene, view: CaptureView) {
        val passes = renderResources.renderPasses
        val width = frameBuffer.width
        val height = frameBuffer.height
        val gameCamera = cameraManager.camera
        val gameTransform = cameraManager.transform
        if (captureRig.aim(view.camera, width, height)) {
            cameraManager.camera = captureRig.camera
            cameraManager.transform = captureRig.transform
        }
        if (!view.ui) passes.geometry.renderer2D.ui.clear()
        val debugOn = passes.debug.isEnabled
        val outlineOn = passes.selectionOutline.isEnabled
        val pickingOn = passes.picking.isEnabled
        passes.debug.isEnabled = false
        passes.selectionOutline.isEnabled = false
        passes.picking.isEnabled = false
        passes.vegetation.settleFades = true
        passes.terrain.unbudgetedUploads = true
        passes.cloudMarch.settled = true
        try {
            renderResources.renderGraph.execute(scene)
        } finally {
            passes.debug.isEnabled = debugOn
            passes.selectionOutline.isEnabled = outlineOn
            passes.picking.isEnabled = pickingOn
            passes.vegetation.settleFades = false
            passes.terrain.unbudgetedUploads = false
            passes.cloudMarch.settled = false
            if (debugOn) renderResources.renderers.debug.beginFrame()
            cameraManager.camera = gameCamera
            cameraManager.transform = gameTransform
        }
    }

    /**
     * Shows the project's splash image over the next frames (an exported game at startup): [path] is the packed
     * `Project.splashPath`, [seconds] its `splashSeconds`. A blank path or 0 s shows none.
     * @return whether a splash is showing.
     */
    fun showSplash(path: String, seconds: Float): Boolean = renderResources.renderers.splash.show(path, seconds)

    val isSplashShowing: Boolean get() = renderResources.renderers.splash.isShowing

    /** See [SplashRenderer.advance]. */
    fun advanceSplash() = renderResources.renderers.splash.advance()

    /** Reads back the last rendered frame at the renderer's size. */
    fun readFrame(): CapturedFrame {
        val target = frameBuffer.target
        val width = target.width
        val height = target.height
        val bytes = width * height * CapturedFrame.BYTES_PER_PIXEL
        val pixels = NativeMemory.alloc(bytes)
        try {
            device().readPixels(target, 0, IntRect(0, 0, width, height), PixelFormat.RGBA8, pixels)
            val rows = ByteArray(bytes)
            pixels.get(0, rows)
            return CapturedFrame.fromBottomUp(width, height, rows)
        } finally {
            NativeMemory.free(pixels)
        }
    }

    /**
     * Starts from a clean slate like a frame does when it draws the picking pass: editor input may call it after
     * ImGui drew.
     */
    fun readPixel(nx: Float, ny: Float): Int {
        val w = renderResources.frameBuffer.width
        val h = renderResources.frameBuffer.height

        val x = (nx * w).toInt()
        val y = (ny * h).toInt()

        val safeX = x.coerceIn(0, w - 1)
        val safeY = y.coerceIn(0, h - 1)

        val picking = renderResources.renderPasses.picking
        if (!picking.isFresh) {
            lastScene?.let { scene ->
                device().beginFrame()
                picking.renderNow(scene)
            }
        }
        picking.requestPick()

        return renderResources.pickingTexture.readPixel(safeX, h - 1 - safeY)
    }

    /** Clears the static impostor baker when it holds this model renderer. */
    fun destroy() {
        gpuResources.disposeAll()

        renderResources.shaders.default.destroy()
        renderResources.shaders.batch.destroy()
        renderResources.shaders.picking.destroy()
        renderResources.shaders.picking3D.destroy()
        renderResources.shaders.debug.destroy()
        renderResources.shaders.skyDome.destroy()
        renderResources.shaders.shadow.destroy()
        renderResources.shaders.splash.destroy()

        renderResources.renderers.skyDome.destroy()
        renderResources.renderers.splash.destroy()
        renderResources.renderers.shadow.destroy()
        renderResources.renderers.debug.destroy()
        renderResources.renderers.skinnedPreview.destroy()
        renderResources.renderPasses.geometry.destroy()
        renderResources.renderPasses.water.destroy()
        renderResources.renderPasses.cloudShadow.destroy()
        renderResources.renderPasses.cloudMarch.destroy()
        renderResources.renderPasses.clouds.destroy()
        renderResources.renderPasses.surfaceMarks.destroy()
        renderResources.renderPasses.worldText.destroy()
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

        val baker = FoliageImpostors.baker
        if (baker is ImpostorBaker && baker.bakesWith(renderResources.renderers.model)) FoliageImpostors.baker = null
    }

    fun resize(width: Int, height: Int) {
        renderResources.frameBuffer.resize(width, height)
        renderResources.pickingTexture.resize(width, height)
        renderResources.renderPasses.picking.resize(width, height)
        cameraManager.resizeFrame(frameBuffer.width, frameBuffer.height)
    }

    /** True when the sample count actually changed and the target was recreated. */
    fun resizeFrameBufferWithMsaa(width: Int, height: Int, msaaSamples: Int): Boolean {
        val changed = renderResources.frameBuffer.setMsaaSamples(msaaSamples)
        if (changed) renderResources.frameBuffer.initialize()
        renderResources.pickingTexture.resize(width, height)
        renderResources.renderPasses.picking.resize(width, height)
        cameraManager.resizeFrame(frameBuffer.width, frameBuffer.height)
        return changed
    }
}
