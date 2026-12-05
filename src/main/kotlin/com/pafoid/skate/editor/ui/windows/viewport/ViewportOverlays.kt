package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.imgui.data.UiConstants.OVERLAY_PADDING
import com.pafoid.skate.editor.imgui.data.UiConstants.SPEED_OVERLAY_HEIGHT
import com.pafoid.skate.editor.imgui.data.UiConstants.TOOLBAR_HEIGHT
import com.pafoid.skate.editor.imgui.data.UiConstants.TRICK_OVERLAY_HEIGHT
import com.pafoid.skate.editor.imgui.data.UiConstants.TRICK_OVERLAY_WIDTH
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.windows.TrickUIWindow
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.ImVec2
import imgui.flag.ImGuiWindowFlags

class ViewportOverlays(
    private val trickUIWindow: TrickUIWindow,
    private val settingsManager: EditorSettingsManager,
    private val strings: StringManager,
) {
    private var trickUIInitialized = false

    fun render(windowPos: ImVec2, windowSize: ImVec2, imageRect: FloatArray, scene: Scene?) {
        // Initialize TrickUIWindow with event subscriptions (once per scene)
        if (scene != null && !trickUIInitialized) {
            trickUIWindow.init(scene)
            trickUIInitialized = true
        }

        renderFpsOverlay(imageRect[0], imageRect[1], imageRect[2], imageRect[3])
        renderSpeedometerOverlay(windowPos, windowSize, scene)
        renderTrickOverlay(windowPos, windowSize)
    }

    /**
     * The counter sits in the top-left corner of the game image itself (EDT-103), so it follows every dock layout.
     * Standard stats-overlay style (EDT-133): a dark translucent rounded panel with white text at the UI font size.
     */
    private fun renderFpsOverlay(imageX: Float, imageY: Float, imageW: Float, imageH: Float) {
        if (imageW <= 0f || imageH <= 0f) return
        val settings = settingsManager.editorSettings
        val text = FpsOverlayLayout.text(ImGui.getIO().framerate, settings.showFpsCounter, settings.showFrameTime, strings::getString) ?: return
        val size = ImVec2()
        ImGui.calcTextSize(size, text)
        val panel = FpsOverlayLayout.panel(imageX, imageY, imageW, imageH, size.x, size.y, OVERLAY_PADDING)
        val draw = ImGui.getWindowDrawList()
        val bg = FpsOverlayLayout.PANEL_COLOR
        draw.addRectFilled(panel[0], panel[1], panel[2], panel[3], ImGui.getColorU32(bg[0], bg[1], bg[2], bg[3]), FpsOverlayLayout.ROUNDING)
        val fg = FpsOverlayLayout.TEXT_COLOR
        draw.addText(panel[0] + FpsOverlayLayout.INNER_PADDING_X, panel[1] + FpsOverlayLayout.INNER_PADDING_Y,
            ImGui.getColorU32(fg[0], fg[1], fg[2], fg[3]), text)
    }

    private fun renderSpeedometerOverlay(windowPos: ImVec2, windowSize: ImVec2, scene: Scene?) {
        // Speedometer Overlay (Bottom Left)
        /*val skateGo = scene?.children?.find { it.name == "Skateboard" }
        val rb = skateGo?.getComponent<RigidBody3D>()
        val velocity = rb?.linearVelocity

        if (velocity != null) {
            val speedMS = sqrt(velocity.x * velocity.x + velocity.y * velocity.y + velocity.z * velocity.z).toFloat()
            val unitSystem = settingsManager.editorSettings.unitSystem
            val speedDisplay: Float
            val unitLabel: String
            if (unitSystem == UnitSystem.METRIC) {
                speedDisplay = speedMS * 3.6f
                unitLabel = "km/h"
            } else {
                speedDisplay = speedMS * 2.23694f
                unitLabel = "mph"
            }
            
            ImGui.setCursorPos(
                windowPos.x + OVERLAY_PADDING,
                windowPos.y + windowSize.y - SPEED_OVERLAY_HEIGHT - OVERLAY_PADDING
            )
            ImGui.beginChild(
                "Speed_Overlay",
                SPEED_OVERLAY_WIDTH,
                SPEED_OVERLAY_HEIGHT,
                false,
                ImGuiWindowFlags.NoBackground or ImGuiWindowFlags.NoDecoration
            )
            ImGui.textColored(1f, 1f, 1f, 1f, "${speedDisplay.roundToInt()} $unitLabel")
            ImGui.endChild()
        }*/
    }
    
    private fun renderTrickOverlay(windowPos: ImVec2, windowSize: ImVec2) {
        // Trick UI Overlay (Bottom Left, above Speedometer)
        val trickX = windowPos.x + OVERLAY_PADDING
        val trickY = windowPos.y + windowSize.y - SPEED_OVERLAY_HEIGHT - TRICK_OVERLAY_HEIGHT - (OVERLAY_PADDING * 2)
        trickUIWindow.imgui(trickX, trickY, TRICK_OVERLAY_WIDTH, TRICK_OVERLAY_HEIGHT)
    }

    fun resetTrickUI() {
        trickUIInitialized = false
    }
}

/** Where and how the FPS panel is drawn: inside the game image, whatever its size or position. */
object FpsOverlayLayout {
    const val INNER_PADDING_X = 8f
    const val INNER_PADDING_Y = 4f
    const val ROUNDING = 4f

    /** Panel fill, RGBA: near-black at 75% so white text stays readable over a white sky. */
    val PANEL_COLOR = floatArrayOf(0.06f, 0.06f, 0.07f, 0.75f)

    /** Text colour, RGBA. */
    val TEXT_COLOR = floatArrayOf(1f, 1f, 1f, 1f)

    /**
     * The counter text with only the parts that are shown ([format] is `StringManager.getString`), or null when both
     * are hidden and no panel is drawn.
     */
    fun text(fps: Float, showFps: Boolean, showFrameTime: Boolean, format: (String, Array<out Any>) -> String): String? = when {
        showFps && showFrameTime -> format("lbl.viewport.fps", arrayOf(fps.toInt(), frameMs(fps)))
        showFps -> format("lbl.viewport.fps_only", arrayOf(fps.toInt()))
        showFrameTime -> format("lbl.viewport.frame_ms", arrayOf(frameMs(fps)))
        else -> null
    }

    /** Frame time in milliseconds for [fps]; 0 when the framerate is not known yet. */
    fun frameMs(fps: Float): Float = if (fps > 0f) 1000f / fps else 0f

    /**
     * The panel rect as (minX, minY, maxX, maxY) around text of [textW] x [textH]: [padding] inside the image's
     * top-left, and shifted back inside an image too small to hold it at that padding.
     */
    fun panel(imageX: Float, imageY: Float, imageW: Float, imageH: Float, textW: Float, textH: Float, padding: Float): FloatArray {
        val w = textW + 2f * INNER_PADDING_X
        val h = textH + 2f * INNER_PADDING_Y
        val x = (imageX + padding).coerceAtMost(imageX + imageW - w).coerceAtLeast(imageX)
        val y = (imageY + padding).coerceAtMost(imageY + imageH - h).coerceAtLeast(imageY)
        return floatArrayOf(x, y, x + w, y + h)
    }

    /** WCAG contrast ratio of [TEXT_COLOR] over [PANEL_COLOR] composited on an opaque [background] (RGB, 0..1). */
    fun contrastOver(background: FloatArray): Double {
        val a = PANEL_COLOR[3]
        val composite = FloatArray(3) { PANEL_COLOR[it] * a + background[it] * (1f - a) }
        val l1 = luminance(TEXT_COLOR)
        val l2 = luminance(composite)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun luminance(c: FloatArray): Double {
        fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * lin(c[0]) + 0.7152 * lin(c[1]) + 0.0722 * lin(c[2])
    }
}
