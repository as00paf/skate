package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.TimelineView
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import imgui.ImGui
import imgui.flag.ImGuiMouseButton

internal const val NAME_W = 180f
internal const val RULER_H = 20f
internal val PATH_LETTER = mapOf(AnimationPath.TRANSLATION to "T", AnimationPath.ROTATION to "R", AnimationPath.SCALE to "S")

/** The Animation editor's time axis, shared by the dope sheet and the curve editor: zoom, scroll, fit and the ruler. */
class ClipTimeline(private val controller: AnimationEditorController) {
    val timeline = TimelineView()
    private var fitFor: Any? = null
    private var scrubbing = false

    /** Fits the whole clip in [keysW] pixels once per opened document, or again after [refit]. */
    fun fitOnce(duration: Float, keysW: Float) {
        if (fitFor !== controller.document) { timeline.fit(duration, keysW); fitFor = controller.document }
    }

    fun refit() { fitFor = null }

    /** Frame ruler with the cleanup tools' range; click or drag to scrub. */
    fun ruler(clip: SkClip, keysX: Float, y0: Float, keysW: Float) {
        val draw = ImGui.getWindowDrawList()
        draw.addRectFilled(keysX, y0, keysX + keysW, y0 + RULER_H, ImGui.getColorU32(0.16f, 0.16f, 0.18f, 1f))
        controller.range?.let { r ->
            val a = timeline.timeToX(r.start, keysX).coerceIn(keysX, keysX + keysW)
            val b = timeline.timeToX(r.endInclusive, keysX).coerceIn(keysX, keysX + keysW)
            draw.addRectFilled(a, y0, b, y0 + RULER_H, ImGui.getColorU32(0.3f, 0.55f, 0.9f, 0.35f))
        }
        for (frame in timeline.rulerFrames(clip.fps, keysW)) {
            val x = timeline.timeToX(frame / clip.fps, keysX)
            draw.addLine(x, y0 + RULER_H - 6f, x, y0 + RULER_H, ImGui.getColorU32(0.6f, 0.6f, 0.6f, 1f))
            draw.addText(x + 2f, y0 + 1f, ImGui.getColorU32(0.75f, 0.75f, 0.75f, 1f), frame.toString())
        }
        ImGui.setCursorScreenPos(keysX, y0)
        ImGui.invisibleButton("##anim_ruler", keysW, RULER_H)
        if (ImGui.isItemActivated()) scrubbing = true
        if (scrubbing && ImGui.isMouseDown(ImGuiMouseButton.Left)) controller.seek(timeline.xToTime(ImGui.getMousePosX(), keysX)) else scrubbing = false
    }
}
