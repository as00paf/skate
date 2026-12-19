package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import org.joml.Vector4f

/**
 * Makes Play mode obvious: while the game plays or is paused, a frame in the theme's warning colour around
 * the viewport image and a tinted band under the hierarchy and inspector headers saying edits are lost on Stop.
 */
object PlayModeIndicator {
    const val FRAME_THICKNESS = 3f
    const val BANNER_BG_ALPHA = 0.28f

    fun mode(engine: Engine): PlayMode = mode(engine.runtimePlaying, engine.paused)

    fun mode(playing: Boolean, paused: Boolean): PlayMode = when {
        !playing -> PlayMode.EDIT
        paused -> PlayMode.PAUSED
        else -> PlayMode.PLAYING
    }

    /** The banner's string key, or null in Edit mode (no banner). */
    fun bannerKey(mode: PlayMode): String? = when (mode) {
        PlayMode.EDIT -> null
        PlayMode.PLAYING -> "play_mode.banner.playing"
        PlayMode.PAUSED -> "play_mode.banner.paused"
    }

    fun showsFrame(mode: PlayMode): Boolean = mode != PlayMode.EDIT

    /** Follows the theme: the warning colour while playing, the accent while paused. */
    fun tint(mode: PlayMode = PlayMode.PLAYING): Vector4f =
        if (mode == PlayMode.PAUSED) ThemeColors.accent else ThemeColors.warning

    data class Band(val y: Float, val width: Float)

    /**
     * Where the band goes at ([x], [y]) in a content row [available] wide. A docked window without tools has its header
     * buttons over that row from [buttonsX] (null when none) down to [buttonsBottom]: the band stops [spacing] before
     * them when its text ([textWidth] plus [paddingX] each side) fits there, and goes under them at full width if not.
     */
    @Suppress("LongParameterList")
    fun band(
        x: Float, y: Float, available: Float, textWidth: Float, paddingX: Float,
        buttonsX: Float?, buttonsBottom: Float, spacing: Float,
    ): Band {
        if (buttonsX == null) return Band(y, available)
        val beside = minOf(available, buttonsX - spacing - x)
        return if (textWidth + paddingX * 2f <= beside) {
            Band(y, beside)
        } else {
            Band(maxOf(y, buttonsBottom + spacing), available)
        }
    }

    /** Frame in screen coordinates around the rectangle ([x], [y], [width], [height]), drawn inside it. */
    @Suppress("LongParameterList") // A rectangle and its mode; the strings are only for the paused label.
    fun drawFrame(mode: PlayMode, x: Float, y: Float, width: Float, height: Float, strings: StringManager? = null) {
        if (!showsFrame(mode) || width <= 0f || height <= 0f) return
        val c = tint(mode)
        val half = FRAME_THICKNESS / 2f
        ImGui.getWindowDrawList().addRect(
            x + half, y + half, x + width - half, y + height - half,
            ImGui.getColorU32(c.x, c.y, c.z, 1f), 0f, 0, FRAME_THICKNESS,
        )
        if (strings != null) drawPausedLabel(strings, mode, x, y)
    }

    /** "Paused" in the frame's top-left corner, so a paused game does not look frozen. */
    private fun drawPausedLabel(strings: StringManager, mode: PlayMode, x: Float, y: Float) {
        if (mode != PlayMode.PAUSED) return
        val c = tint(mode)
        val text = strings.getString("play_mode.frame.paused")
        val pad = ImGui.getStyle().framePaddingX
        val size = ImGui.calcTextSize(text)
        val list = ImGui.getWindowDrawList()
        val left = x + FRAME_THICKNESS
        val top = y + FRAME_THICKNESS
        val fill = ImGui.getColorU32(c.x, c.y, c.z, 1f)
        list.addRectFilled(left, top, left + size.x + pad * 2f, top + size.y + pad, fill)
        list.addText(left + pad, top + pad / 2f, ImGui.getColorU32(0f, 0f, 0f, 1f), text)
    }

    /**
     * A tinted band with the banner text at the cursor, as wide as the content; call right after [window]'s header.
     * A docked window without tools has its header buttons over its first content row: see [band].
     */
    fun banner(strings: StringManager, mode: PlayMode, window: EditorWindow? = null) {
        val key = bannerKey(mode) ?: return
        val c = tint(mode)
        val text = strings.getString(key)
        val style = ImGui.getStyle()
        val x = ImGui.getCursorScreenPosX()
        val overlay = window?.cornerOverlay?.takeIf { it.frame == ImGui.getFrameCount() }
        val band = band(
            x, ImGui.getCursorScreenPosY(), ImGui.getContentRegionAvailX(),
            ImGui.calcTextSize(text).x, style.framePaddingX,
            overlay?.x, overlay?.let { it.y + it.height } ?: 0f, style.itemSpacingX,
        )
        val y = band.y
        val width = band.width
        val height = ImGui.getTextLineHeight() + style.framePaddingY * 2f
        val list = ImGui.getWindowDrawList()
        val fill = ImGui.getColorU32(c.x, c.y, c.z, BANNER_BG_ALPHA)
        list.addRectFilled(x, y, x + width, y + height, fill, style.frameRounding)
        list.addRect(x, y, x + width, y + height, ImGui.getColorU32(c.x, c.y, c.z, 1f), style.frameRounding)
        ImGui.setCursorScreenPos(x + style.framePaddingX, y + style.framePaddingY)
        // A window narrower than the text cuts it rather than letting it run past the band.
        ImGui.pushClipRect(x, y, x + width, y + height, true)
        ImGui.textColored(c.x, c.y, c.z, 1f, text)
        ImGui.popClipRect()
        Tooltips.text(strings.getString("play_mode.banner.tooltip"))
        ImGui.setCursorScreenPos(x, y + height + style.itemSpacingY)
        // Keeps the window's content size in step with the cursor move.
        ImGui.dummy(0f, 0f)
    }
}
