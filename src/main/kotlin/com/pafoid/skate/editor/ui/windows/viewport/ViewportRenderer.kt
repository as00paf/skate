package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.settings.SIMULATED_NOTCH_PIXELS
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.systems.ScreenshotFolder
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.engine.utils.ScreenshotUtils
import imgui.ImGui
import imgui.ImVec2
import java.io.File

class ViewportRenderer(
    private val engine: Engine,
    private val aspectPreview: () -> ViewportAspect = { ViewportAspect() },
    /** The project's FIXED aspect, or 0: what the preview follows when it has no preset. */
    private val projectAspect: () -> Float = { 0f },
    private val screenshotDir: () -> File = { ScreenshotFolder.resolve(null) },
) {
    var imageScreenPosX = 0f
    var imageScreenPosY = 0f
    var imageSizeX = 0f
    var imageSizeY = 0f

    /** The game UI's safe area in framebuffer pixels: the simulated notch of the aspect preview. */
    var safeArea: UiInsets = UiInsets.NONE
        private set

    /** Draws the game image in [panelSize] at the preview's ratio, centred with bars, and the simulated notch. */
    fun render(panelSize: ImVec2) {
        val panelPos = ImVec2()
        ImGui.getCursorScreenPos(panelPos)
        val image = ViewportImageLayout.imageRect(panelSize.x, panelSize.y, previewAspect())
        imageScreenPosX = panelPos.x + image.x
        imageScreenPosY = panelPos.y + image.y
        imageSizeX = image.width
        imageSizeY = image.height

        val drawList = ImGui.getWindowDrawList()
        if (image.width < panelSize.x || image.height < panelSize.y) {
            val bars = ImGui.getColorU32(0.04f, 0.04f, 0.04f, 1f)
            drawList.addRectFilled(panelPos.x, panelPos.y, panelPos.x + panelSize.x, panelPos.y + panelSize.y, bars)
        }
        ImGui.setCursorScreenPos(imageScreenPosX, imageScreenPosY)
        val texId = engine.renderer.frameBuffer.getTextureId()
        ImGui.image(texId.toLong(), imageSizeX, imageSizeY, 0f, 1f, 1f, 0f)
        UiProbe.item(IMAGE_KEY)

        val screenImage = ViewRect(imageScreenPosX, imageScreenPosY, imageSizeX, imageSizeY)
        ViewportImageLayout.insetRects(screenImage, safeArea, dpiScale).forEach { r ->
            drawList.addRectFilled(r.x, r.y, r.x + r.width, r.y + r.height, ImGui.getColorU32(0f, 0f, 0f, 0.55f))
        }
    }

    private fun previewAspect(): Float = aspectPreview().aspect(projectAspect())

    /** Scale of the monitor hosting the viewport window (1 on standard DPI, 2 on HiDPI), refreshed each frame. */
    var dpiScale = 1f

    fun updateFramebuffer() {
        dpiScale = sanitizeDpiScale(ImGui.getWindowViewport().dpiScale)
        val fbWidth = framebufferExtent(imageSizeX, dpiScale)
        val fbHeight = framebufferExtent(imageSizeY, dpiScale)

        // Skip if dimensions are invalid or unchanged
        if (fbWidth <= 0 || fbHeight <= 0) return

        val notch = framebufferExtent(SIMULATED_NOTCH_PIXELS.toFloat(), dpiScale)
        safeArea = aspectPreview().safeArea(fbWidth, fbHeight, notch)
        engine.uiDisplay.safeArea = safeArea
        engine.uiDisplay.dpiScale = dpiScale

        val currentFb = engine.renderer.frameBuffer
        if (currentFb.width != fbWidth || currentFb.height != fbHeight) {
            engine.resizeFrameBuffer(fbWidth, fbHeight)
        }
    }

    fun captureScreenshot() {
        val frameBuffer = engine.renderer.frameBuffer
        if (frameBuffer.width <= 0 || frameBuffer.height <= 0) {
            engine.logger.logEditor("Screenshot skipped: the viewport has no size yet", LogLevel.WARN)
            return
        }
        val dir = screenshotDir()
        runCatching { ScreenshotUtils.takeScreenshot(frameBuffer.target, engine.device, dir, ::onScreenshotSaved) }
            .onSuccess { engine.logger.logEditor("Screenshot captured (${frameBuffer.width}x${frameBuffer.height})") }
            .onFailure { engine.logger.logEditor("Screenshot failed: ${it.message}", LogLevel.ERROR) }
    }

    /** Runs on the writer thread: the logger and the toast are both thread-safe. */
    internal fun onScreenshotSaved(result: Result<File>) {
        val strings = engine.stringManager
        result.onSuccess { file ->
            engine.logger.logEditor("Screenshot saved to ${file.absolutePath}", LogLevel.ACTION)
            EditorToast.show(strings.getString("toast.screenshot_saved", file.absolutePath))
        }.onFailure {
            engine.logger.logEditor("Screenshot failed: ${it.message}", LogLevel.ERROR)
            EditorToast.show(strings.getString("toast.screenshot_failed", it.message ?: ""))
        }
    }

    companion object {
        const val IMAGE_KEY = "viewport.image"

        fun sanitizeDpiScale(scale: Float): Float = if (scale.isFinite() && scale > 0f) scale else 1f

        fun framebufferExtent(logical: Float, dpiScale: Float): Int =
            Math.round(logical * sanitizeDpiScale(dpiScale))
    }
}
