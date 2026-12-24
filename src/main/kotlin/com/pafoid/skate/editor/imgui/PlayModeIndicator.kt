package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.theme.ThemeColors
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import org.joml.Vector4f

object PlayModeIndicator {
    const val FRAME_THICKNESS = 3f
    const val BANNER_BG_ALPHA = 0.28f

    fun mode(engine: Engine): PlayMode = mode(engine.runtimePlaying, engine.paused && !engine.isHeldForLoading)

    fun mode(playing: Boolean, paused: Boolean): PlayMode = when {
        !playing -> PlayMode.EDIT
        paused -> PlayMode.PAUSED
        else -> PlayMode.PLAYING
    }

    fun bannerKey(mode: PlayMode): String? = when (mode) {
        PlayMode.EDIT -> null
        PlayMode.PLAYING -> "play_mode.banner.playing"
        PlayMode.PAUSED -> "play_mode.banner.paused"
    }

    fun showsFrame(mode: PlayMode): Boolean = mode != PlayMode.EDIT

    fun tint(mode: PlayMode = PlayMode.PLAYING): Vector4f =
        if (mode == PlayMode.PAUSED) ThemeColors.accent else ThemeColors.warning

    data class Band(val y: Float, val width: Float)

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

    @Suppress("LongParameterList")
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
            overlay?.x, overlay?.let { it.y + it.size.height } ?: 0f, style.itemSpacingX,
        )
        val y = band.y
        val width = band.width
        val height = ImGui.getTextLineHeight() + style.framePaddingY * 2f
        val list = ImGui.getWindowDrawList()
        val fill = ImGui.getColorU32(c.x, c.y, c.z, BANNER_BG_ALPHA)
        list.addRectFilled(x, y, x + width, y + height, fill, style.frameRounding)
        list.addRect(x, y, x + width, y + height, ImGui.getColorU32(c.x, c.y, c.z, 1f), style.frameRounding)
        ImGui.setCursorScreenPos(x + style.framePaddingX, y + style.framePaddingY)
        ImGui.pushClipRect(x, y, x + width, y + height, true)
        ImGui.textColored(c.x, c.y, c.z, 1f, text)
        ImGui.popClipRect()
        Tooltips.text(strings.getString("play_mode.banner.tooltip"))
        ImGui.setCursorScreenPos(x, y + height + style.itemSpacingY)
        ImGui.dummy(0f, 0f)
    }
}
