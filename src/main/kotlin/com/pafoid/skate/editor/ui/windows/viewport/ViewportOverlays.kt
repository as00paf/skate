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

    /** The counter sits in the top-left corner of the game image itself (EDT-103), so it follows every dock layout. */
    private fun renderFpsOverlay(imageX: Float, imageY: Float, imageW: Float, imageH: Float) {
        if (imageW <= 0f || imageH <= 0f) return
        val text = strings.getString("lbl.viewport.fps", ImGui.getIO().framerate.toInt())
        val size = ImVec2()
        ImGui.calcTextSize(size, text)
        size.x *= FpsOverlayLayout.FONT_SCALE
        size.y *= FpsOverlayLayout.FONT_SCALE
        val origin = FpsOverlayLayout.origin(imageX, imageY, imageW, imageH, size.x, size.y, OVERLAY_PADDING)
        val draw = ImGui.getWindowDrawList()
        val font = ImGui.getFont()
        val fontSize = (ImGui.getFontSize() * FpsOverlayLayout.FONT_SCALE).toInt()
        val outline = ImGui.getColorU32(1f, 1f, 1f, 1f)
        for ((dx, dy) in FpsOverlayLayout.OUTLINE_OFFSETS) draw.addText(font, fontSize, origin.x + dx, origin.y + dy, outline, text)
        draw.addText(font, fontSize, origin.x, origin.y, ImGui.getColorU32(0.4f, 0.4f, 0.4f, 1f), text)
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

/** Where the FPS text goes: inside the game image, whatever its size or position. */
object FpsOverlayLayout {
    /** The counter is drawn smaller than the default UI font. */
    const val FONT_SCALE = 0.75f

    /** Outline thickness in pixels. */
    const val OUTLINE_THICKNESS = 2f

    /** Offsets on the 1 px and 2 px rings that stamp a solid white outline around the gray text. */
    val OUTLINE_OFFSETS: List<Pair<Float, Float>> =
        (-2..2).flatMap { x -> (-2..2).map { y -> x.toFloat() to y.toFloat() } }.filter { it != 0f to 0f }

    /** The text's top-left corner: [padding] inside the image's top-left, kept inside a rect too small for it. */
    fun origin(imageX: Float, imageY: Float, imageW: Float, imageH: Float, textW: Float, textH: Float, padding: Float): ImVec2 {
        val x = (imageX + padding).coerceAtMost(imageX + imageW - textW - OUTLINE_THICKNESS).coerceAtLeast(imageX + OUTLINE_THICKNESS)
        val y = (imageY + padding).coerceAtMost(imageY + imageH - textH - OUTLINE_THICKNESS).coerceAtLeast(imageY + OUTLINE_THICKNESS)
        return ImVec2(x, y)
    }
}
