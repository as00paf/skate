package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorWiring
import com.pafoid.skate.editor.animation.clipeditor.widestFrameNumber
import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.SKANIM_EXTENSION
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.eulerDegToQuat
import com.pafoid.skate.engine.animation.edit.quatToEulerDeg
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiTabItemFlags
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImFloat
import imgui.type.ImInt
import imgui.type.ImString
import java.io.File
import kotlin.math.abs
import org.joml.Quaternionf
import org.joml.Vector3f
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs

/**
 * Animation editor (ANI-14, ANI-12 §2.1): opens a `.skanim` clip; timeline with scrubbing and playback, dope sheet
 * (select, box-select, drag, copy/paste, delete, key selected bones), curve editor with tangent modes (ANI-15), events
 * track, key and clip inspector (value, time, retime, trim, fps, loop), cleanup tools for mocap (resample, reduce,
 * smooth, foot lock, mirror, trim to range, loop seam; ANI-15) and a skeleton preview on the skater or the selected
 * rig. Every edit is undoable.
 * All state and actions live in [AnimationEditorController].
 */
class AnimationEditorWindow(
    private val engine: Engine,
    editor: Editor,
    private val projectManager: ProjectManager,
    private val controller: AnimationEditorController = AnimationEditorWiring.create(engine, editor),
) : EditorWindow("window.animation_editor") {

    override val icon: String get() = Icons.FILM
    override val relatedWindows: List<String> get() = listOf("window.video_to_animation")

    private val strings = engine.stringManager
    private val clipTimeline = ClipTimeline(controller)
    private val curveEditor = AnimationCurveEditor(controller, strings, clipTimeline)
    private val ikCurveEditor = AnimationIkCurveEditor(controller, strings, clipTimeline)
    private val cleanup = AnimationCleanupTools(controller, strings)
    private val posePreview = AnimationPosePreview(engine, controller, strings)
    private val filter = ImString(128)
    private val eventName = ImString(128)
    private val scaleFactor = ImFloat(1f)
    private val durationField = ImFloat(1f)
    private val fpsField = ImFloat(30f)
    private val valueField = FloatArray(3)
    private val keyFrameField = ImInt(0)
    private var editedKey: KeyRef? = null
    private var boxStart: FloatArray? = null
    private var keyDragStartX = 0f
    private var eventDragging = false
    private var warpDragging = false
    private var warpPressX = 0f
    private val warpName = ImString(64)
    private val warpStartField = ImInt(0)
    private val warpEndField = ImInt(0)
    private var editedWarp: SkWarpWindow? = null

    private enum class SheetTab { DOPE, CURVES, IK }

    /** Tab to bring to front on the next frame. */
    private var requestedTab: SheetTab? = null

    /** Brings the Curves tab (or the dope sheet) to front. */
    fun showCurves(curves: Boolean = true) { requestedTab = if (curves) SheetTab.CURVES else SheetTab.DOPE }

    /** Brings the IK weights tab to front (ANI-32). */
    fun showIkWeights() { requestedTab = SheetTab.IK }

    override fun imgui() {
        if (beginWindow(strings, ImGuiWindowFlags.NoScrollbar)) {
            controller.refresh()
            controller.tick(ImGui.getIO().deltaTime)
            // The toolbar is the header's tools row, with Maximize and `?` at its right end.
            header(strings) { toolbar() }
            controller.error?.let { MImGui.errorText(strings.getString("lbl.animation_editor.error", it)) }
            val clip = controller.clip
            if (clip == null) {
                MImGui.textDisabled(strings.getString("lbl.animation_editor.no_clip"))
            } else {
                shortcuts()
                val avail = ImGui.getContentRegionAvailY()
                val previewH = (avail * 0.4f).coerceIn(140f, 360f)
                val inspectorW = 260f
                if (ImGui.beginChild("##anim_sheet", ImGui.getContentRegionAvailX() - inspectorW - 8f, avail - previewH - 8f, false, ImGuiWindowFlags.NoScrollbar)) {
                    if (ImGui.beginTabBar("##anim_sheet_tabs")) {
                        val pick = requestedTab
                        requestedTab = null
                        fun flags(tab: SheetTab) = if (pick == tab) ImGuiTabItemFlags.SetSelected else 0
                        if (ImGui.beginTabItem(strings.label("lbl.animation_editor.tab_dope"), flags(SheetTab.DOPE))) { dopeSheet(clip); ImGui.endTabItem() }
                        if (ImGui.beginTabItem(strings.label("lbl.animation_editor.tab_curves"), flags(SheetTab.CURVES))) { curveEditor.render(clip); ImGui.endTabItem() }
                        if (ImGui.beginTabItem(strings.label("lbl.animation_editor.tab_ik"), flags(SheetTab.IK))) { ikCurveEditor.render(clip); ImGui.endTabItem() }
                        ImGui.endTabBar()
                    }
                }
                ImGui.endChild()
                ImGui.sameLine()
                if (ImGui.beginChild("##anim_inspector", inspectorW, avail - previewH - 8f, true)) inspector(clip)
                ImGui.endChild()
                if (ImGui.beginChild("##anim_preview", 0f, 0f, true, ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse)) posePreview.render()
                ImGui.endChild()
            }
        }
        ImGui.end()
    }


    private fun toolbar() {
        val clip = controller.clip
        val doc = controller.document
        val current = doc?.let { (if (it.dirty) "* " else "") + it.file.name } ?: strings.getString("lbl.animation_editor.choose_clip")
        ImGui.setNextItemWidth(200f)
        if (ImGui.beginCombo(strings.label("lbl.animation_editor.clip"), current)) {
            val clips = projectClips()
            if (clips.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animation_editor.no_project_clips"))
            for (f in clips) if (ImGui.selectable(f.name, f.absolutePath == doc?.file?.path)) controller.open(f)
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animation_editor.clip.tooltip"))
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.FOLDER_OPEN), "btn.animation_editor.open")) pickClip()?.let { controller.open(it) }
        if (clip == null) return
        ImGui.sameLine()
        ImGui.beginDisabled(doc?.dirty != true)
        if (strings.tippedWith(ImGui.button(Icons.SAVE), "btn.animation_editor.save")) controller.save()
        ImGui.endDisabled()

        ImGui.sameLine(); ImGui.text("|"); ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.ARROW_LEFT}${Icons.ARROW_LEFT}"), "btn.animation_editor.to_start")) controller.toStart()
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.ARROW_LEFT), "btn.animation_editor.prev_frame")) controller.stepFrames(-1)
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(if (controller.playing) Icons.PAUSE else Icons.PLAY), "btn.animation_editor.play")) controller.togglePlay()
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.ARROW_RIGHT), "btn.animation_editor.next_frame")) controller.stepFrames(1)
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.ARROW_RIGHT}${Icons.ARROW_RIGHT}"), "btn.animation_editor.to_end")) controller.toEnd()
        ImGui.sameLine()
        frameIndicator()

        ImGui.sameLine()
        if (ImGui.checkbox(strings.label("lbl.animation_editor.loop"), clip.loop)) controller.setLoop(!clip.loop)
        Tooltips.always(strings.getString("lbl.animation_editor.loop.tooltip"))
        ImGui.sameLine()
        if (ImGui.checkbox(strings.label("lbl.animation_editor.snap"), controller.snap)) controller.snap = !controller.snap
        Tooltips.always(strings.getString("lbl.animation_editor.snap.tooltip"))
        ImGui.sameLine()
        ImGui.setNextItemWidth(90f)
        val speed = floatArrayOf(controller.speed)
        if (ImGui.sliderFloat(strings.label("lbl.animation_editor.speed"), speed, 0.1f, 2f, "%.2fx")) controller.speed = speed[0]
        Tooltips.always(strings.getString("lbl.animation_editor.speed.tooltip"))
        ImGui.sameLine()
        ImGui.setNextItemWidth(130f)
        val rigs = TargetRig.entries
        val rigKeys = mapOf(TargetRig.SKATER to "lbl.mocap.target.skater", TargetRig.SELECTED to "lbl.mocap.target.selected")
        if (ImGui.beginCombo(strings.label("lbl.animation_editor.rig"), strings.getString(rigKeys.getValue(controller.rig)))) {
            for (r in rigs) if (ImGui.selectable(strings.getString(rigKeys.getValue(r)), r == controller.rig)) controller.rig = r
            ImGui.endCombo()
        }
        Tooltips.always(strings.getString("lbl.animation_editor.rig.tooltip"))
    }

    /** Widest frame label seen for [frameLabelFor]: the indicator never shrinks, so the widgets after it stay put. */
    private var frameLabelWidth = 0f
    private var frameLabelFor: Any? = null

    /** "Frame n / last" in a fixed-width slot sized for the clip's largest frame number (ANI-27). */
    private fun frameIndicator() {
        val last = controller.lastFrame
        val key = controller.document to last
        if (frameLabelFor != key) {
            frameLabelFor = key
            frameLabelWidth = ImGui.calcTextSize(strings.getString("lbl.animation_editor.frame", widestFrameNumber(last), last)).x
        }
        val text = strings.getString("lbl.animation_editor.frame", controller.currentFrame, last)
        frameLabelWidth = maxOf(frameLabelWidth, ImGui.calcTextSize(text).x)
        val x = ImGui.getCursorPosX()
        ImGui.text(text)
        ImGui.sameLine(x + frameLabelWidth)
        ImGui.dummy(0f, 0f)
    }


    private data class Row(val bone: String, val path: AnimationPath, val firstOfBone: Boolean)

    private fun rows(clip: SkClip): List<Row> {
        val f = filter.get().trim()
        val tracks = clip.tracks.filter { f.isEmpty() || it.bone.contains(f, ignoreCase = true) }
        var last: String? = null
        return tracks.map { Row(it.bone, it.path, it.bone != last).also { _ -> last = it.bone } }
    }

    private fun dopeSheet(clip: SkClip) {
        ImGui.setNextItemWidth(NAME_W - 8f)
        ImGui.inputTextWithHint("##anim_filter", strings.getString("lbl.animation_editor.filter_hint"), filter)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.key_bones")), "btn.animation_editor.key_bones")) controller.keySelectedBones()
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.EXPAND), "btn.animation_editor.fit")) clipTimeline.refit()

        val draw = ImGui.getWindowDrawList()
        val x0 = ImGui.getCursorScreenPosX()
        val y0 = ImGui.getCursorScreenPosY()
        val width = ImGui.getContentRegionAvailX()
        val keysX = x0 + NAME_W
        val keysW = (width - NAME_W).coerceAtLeast(50f)
        clipTimeline.fitOnce(clip.duration, keysW)
        val mouseX = ImGui.getMousePosX()
        val mouseY = ImGui.getMousePosY()
        val ctrl = ImGui.getIO().keyCtrl
        val shift = ImGui.getIO().keyShift

        clipTimeline.ruler(clip, keysX, y0, keysW)
        val endX = clipTimeline.timeline.timeToX(clip.duration, keysX)

        // Events row.
        val evY = y0 + RULER_H
        draw.addRectFilled(x0, evY, x0 + width, evY + ROW_H, ImGui.getColorU32(0.13f, 0.13f, 0.15f, 1f))
        draw.addText(x0 + 4f, evY + 2f, ImGui.getColorU32(0.85f, 0.85f, 0.6f, 1f), strings.getString("lbl.animation_editor.events"))
        ImGui.setCursorScreenPos(keysX, evY)
        ImGui.invisibleButton("##anim_events", keysW, ROW_H)
        val eventsHovered = ImGui.isItemHovered()
        var hitEvent = -1
        clip.events.forEachIndexed { i, e ->
            val x = clipTimeline.timeline.timeToX(e.time, keysX)
            val selected = controller.selectedEvent == i
            val c = if (selected) ImGui.getColorU32(1f, 0.8f, 0.2f, 1f) else ImGui.getColorU32(0.9f, 0.6f, 0.2f, 1f)
            draw.addTriangleFilled(x - 5f, evY + 3f, x + 5f, evY + 3f, x, evY + ROW_H - 3f, c)
            draw.addText(x + 6f, evY + 2f, ImGui.getColorU32(0.8f, 0.8f, 0.8f, 1f), e.name)
            if (eventsHovered && abs(mouseX - x) <= 6f) hitEvent = i
        }
        if (hitEvent >= 0 && eventsHovered) Tooltips.always(clip.events[hitEvent].name)
        if (ImGui.isItemActivated()) {
            if (hitEvent >= 0) { controller.beginEventDrag(hitEvent); eventDragging = true } else controller.selectEvent(null)
        }
        if (eventDragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) controller.dragEventTo(clipTimeline.timeline.xToTime(mouseX, keysX))
            else { controller.endDrag(); eventDragging = false }
        }

        warpRow(clip, x0, evY + ROW_H, width, keysX, keysW, mouseX)

        // Track rows in a scrolling child.
        val tracksY = evY + 2 * ROW_H
        ImGui.setCursorScreenPos(x0, tracksY)
        val rows = rows(clip)
        if (ImGui.beginChild("##anim_tracks", width, 0f, false)) {
            val dl = ImGui.getWindowDrawList()
            val top = ImGui.getCursorScreenPosY()
            val visibleTop = ImGui.getWindowPosY()
            val visibleBottom = visibleTop + ImGui.getWindowHeight()
            ImGui.invisibleButton("##anim_rows", width, (rows.size * ROW_H).coerceAtLeast(ROW_H))
            val hovered = ImGui.isItemHovered()
            var hitKey: KeyRef? = null
            var hitRow = -1
            rows.forEachIndexed { r, row ->
                val y = top + r * ROW_H
                if (y + ROW_H < visibleTop || y > visibleBottom) return@forEachIndexed
                if (r % 2 == 0) dl.addRectFilled(x0, y, x0 + width, y + ROW_H, ImGui.getColorU32(1f, 1f, 1f, 0.03f))
                val boneSelected = row.bone in controller.selectedBones
                val nameColor = if (boneSelected) ImGui.getColorU32(0.4f, 0.8f, 1f, 1f) else ImGui.getColorU32(0.85f, 0.85f, 0.85f, 1f)
                if (row.firstOfBone) dl.addText(x0 + 4f, y + 2f, nameColor, row.bone)
                dl.addText(x0 + NAME_W - 16f, y + 2f, ImGui.getColorU32(0.6f, 0.6f, 0.6f, 1f), PATH_LETTER.getValue(row.path))
                if (hovered && mouseY >= y && mouseY < y + ROW_H) hitRow = r
                val track = clip.track(row.bone, row.path) ?: return@forEachIndexed
                for (k in track.keys) {
                    val x = clipTimeline.timeline.timeToX(k.time, keysX)
                    if (x < keysX - 6f || x > keysX + keysW + 6f) continue
                    val ref = KeyRef(row.bone, row.path, k.time)
                    val sel = ref in controller.selection
                    val c = if (sel) ImGui.getColorU32(1f, 0.85f, 0.25f, 1f) else ImGui.getColorU32(0.75f, 0.75f, 0.8f, 1f)
                    val cy = y + ROW_H / 2f
                    dl.addQuadFilled(x, cy - 5f, x + 5f, cy, x, cy + 5f, x - 5f, cy, c)
                    if (hovered && abs(mouseX - x) <= 6f && abs(mouseY - cy) <= ROW_H / 2f) hitKey = ref
                }
            }
            // Clip end and playhead over the rows.
            val bottom = top + rows.size * ROW_H
            dl.addLine(endX, top, endX, bottom, ImGui.getColorU32(0.5f, 0.5f, 0.5f, 1f), 1f)
            interactRows(clip, rows, hovered, hitKey, hitRow, top, keysX, mouseX, mouseY, ctrl, shift)
            boxStart?.let { b -> dl.addRect(b[0], b[1], mouseX, mouseY, ImGui.getColorU32(0.4f, 0.7f, 1f, 1f)) }
            if (hovered && ctrl && ImGui.getIO().mouseWheel != 0f) {
                clipTimeline.timeline.zoom(if (ImGui.getIO().mouseWheel > 0f) 1.2f else 1f / 1.2f, mouseX, keysX)
            } else if (hovered && shift && ImGui.getIO().mouseWheel != 0f) {
                clipTimeline.timeline.scroll -= ImGui.getIO().mouseWheel * 40f / clipTimeline.timeline.pxPerSecond
            }
            clipTimeline.timeline.clampScroll(clip.duration, keysW)
        }
        ImGui.endChild()
        // Playhead over ruler, events and rows.
        val px = clipTimeline.timeline.timeToX(controller.time, keysX)
        if (px >= keysX && px <= keysX + keysW) {
            draw.addLine(px, y0, px, y0 + ImGui.getWindowHeight(), ImGui.getColorU32(1f, 0.3f, 0.3f, 1f), 1.5f)
        }
    }


    /**
     * Warp row (ANI-47): each warp window is a bar. Drag along empty space to add one, drag a bar to move it, drag
     * one of its edges to resize it; click selects it for the inspector.
     */
    private fun warpRow(clip: SkClip, x0: Float, y: Float, width: Float, keysX: Float, keysW: Float, mouseX: Float) {
        val draw = ImGui.getWindowDrawList()
        val timeline = clipTimeline.timeline
        draw.addRectFilled(x0, y, x0 + width, y + ROW_H, ImGui.getColorU32(0.12f, 0.14f, 0.16f, 1f))
        draw.addText(x0 + 4f, y + 2f, ImGui.getColorU32(0.55f, 0.85f, 0.95f, 1f), strings.getString("lbl.animation_editor.warps"))
        ImGui.setCursorScreenPos(keysX, y)
        ImGui.invisibleButton("##anim_warps", keysW, ROW_H)
        val hovered = ImGui.isItemHovered()
        var hit: Pair<SkWarpWindow, AnimationEditorController.WarpDragMode>? = null
        for (w in clip.warpWindows) {
            val xa = timeline.timeToX(w.start, keysX)
            val xb = timeline.timeToX(w.end, keysX)
            val selected = controller.selectedWarp == w.name
            val fill = if (selected) ImGui.getColorU32(0.3f, 0.75f, 0.95f, 0.75f) else ImGui.getColorU32(0.25f, 0.55f, 0.75f, 0.55f)
            draw.addRectFilled(xa, y + 3f, xb, y + ROW_H - 3f, fill, 3f)
            if (selected) draw.addRect(xa, y + 3f, xb, y + ROW_H - 3f, ImGui.getColorU32(1f, 0.85f, 0.25f, 1f), 3f)
            draw.pushClipRect(xa, y, xb, y + ROW_H, true)
            draw.addText(xa + 4f, y + 2f, ImGui.getColorU32(1f, 1f, 1f, 1f), w.name)
            draw.popClipRect()
            if (hovered && hit == null && mouseX >= xa - EDGE && mouseX <= xb + EDGE) {
                hit = w to when {
                    abs(mouseX - xa) <= EDGE -> AnimationEditorController.WarpDragMode.START
                    abs(mouseX - xb) <= EDGE -> AnimationEditorController.WarpDragMode.END
                    else -> AnimationEditorController.WarpDragMode.MOVE
                }
            }
        }
        hit?.let { (w, _) ->
            Tooltips.always(strings.getString("lbl.animation_editor.warp_tooltip", w.name, Math.round(w.start * clip.fps), Math.round(w.end * clip.fps)))
        }
        if (hovered && hit == null) Tooltips.always(strings.getString("lbl.animation_editor.warps.tooltip"))
        if (ImGui.isItemActivated()) {
            val t = timeline.xToTime(mouseX, keysX)
            val (w, mode) = hit ?: (null to AnimationEditorController.WarpDragMode.CREATE)
            controller.beginWarpDrag(mode, t, w?.name)
            warpDragging = true
            warpPressX = mouseX
        }
        if (warpDragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) controller.dragWarpTo(timeline.xToTime(mouseX, keysX))
            else {
                val click = abs(mouseX - warpPressX) < 3f
                val created = controller.selectedWarp
                controller.endDrag()
                warpDragging = false
                // A click on empty space moves the playhead there, like the dope sheet.
                if (click && created == null) controller.seek(timeline.xToTime(mouseX, keysX))
            }
        }
    }

    private fun interactRows(
        clip: SkClip, rows: List<Row>, hovered: Boolean, hitKey: KeyRef?, hitRow: Int, top: Float, keysX: Float,
        mouseX: Float, mouseY: Float, ctrl: Boolean, shift: Boolean,
    ) {
        if (ImGui.isItemActivated()) {
            when {
                hitKey != null -> {
                    if (ctrl || shift) controller.selectKey(hitKey, additive = true)
                    else if (hitKey !in controller.selection) controller.selectKey(hitKey)
                    controller.beginKeyDrag()
                    keyDragStartX = mouseX
                }
                hitRow >= 0 && mouseX < keysX -> controller.selectBone(rows[hitRow].bone, additive = ctrl)
                else -> boxStart = floatArrayOf(mouseX, mouseY)
            }
        }
        if (controller.dragging && !eventDragging && !warpDragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) controller.dragKeys((mouseX - keyDragStartX) / clipTimeline.timeline.pxPerSecond)
            else controller.endDrag()
        }
        val box = boxStart
        if (box != null && !ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            boxStart = null
            if (abs(mouseX - box[0]) < 3f && abs(mouseY - box[1]) < 3f) {
                // A click on empty sheet: clear the selection and move the playhead there.
                if (!ctrl) controller.clearSelection()
                controller.seek(clipTimeline.timeline.xToTime(mouseX, keysX))
            } else {
                val r0 = ((minOf(box[1], mouseY) - top) / ROW_H).toInt().coerceAtLeast(0)
                val r1 = ((maxOf(box[1], mouseY) - top) / ROW_H).toInt().coerceAtMost(rows.size - 1)
                val tracks = if (r0 <= r1) rows.subList(r0, r1 + 1).map { it.bone to it.path } else emptyList()
                controller.selectBox(tracks, clipTimeline.timeline.xToTime(box[0], keysX), clipTimeline.timeline.xToTime(mouseX, keysX), additive = ctrl)
            }
        }
        if (hovered && hitKey != null) Tooltips.always(strings.getString("lbl.animation_editor.key_tooltip", hitKey.bone, PATH_LETTER.getValue(hitKey.path), Math.round(hitKey.time * clip.fps)))
    }

    private fun shortcuts() {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows) || ImGui.getIO().wantTextInput) return
        val ctrl = ImGui.getIO().keyCtrl
        when {
            ImGui.isKeyPressed(ImGuiKey.Delete) -> when {
                controller.selectedWarp != null -> controller.removeWarpWindow(controller.selectedWarp!!)
                controller.selectedEvent != null -> controller.deleteEvent(controller.selectedEvent!!)
                else -> controller.deleteSelectedKeys()
            }
            ctrl && ImGui.isKeyPressed(ImGuiKey.C) -> controller.copySelection()
            ctrl && ImGui.isKeyPressed(ImGuiKey.X) -> controller.cutSelection()
            ctrl && ImGui.isKeyPressed(ImGuiKey.V) -> controller.paste()
            ctrl && ImGui.isKeyPressed(ImGuiKey.A) -> controller.selectAllKeys()
            ImGui.isKeyPressed(ImGuiKey.K) -> controller.keySelectedBones()
            ImGui.isKeyPressed(ImGuiKey.Space) -> controller.togglePlay()
            ImGui.isKeyPressed(ImGuiKey.LeftArrow) -> controller.stepFrames(-1)
            ImGui.isKeyPressed(ImGuiKey.RightArrow) -> controller.stepFrames(1)
            ImGui.isKeyPressed(ImGuiKey.Home) -> controller.toStart()
            ImGui.isKeyPressed(ImGuiKey.End) -> controller.toEnd()
            ImGui.isKeyPressed(ImGuiKey.Escape) -> { controller.cancelDrag(); boxStart = null }
        }
    }


    private fun inspector(clip: SkClip) {
        val key = controller.singleKey
        if (key != null) keyInspector(clip, key)
        else if (controller.selection.size > 1) {
            ImGui.text(strings.getString("lbl.animation_editor.keys_selected", controller.selection.size))
            ImGui.setNextItemWidth(100f)
            ImGui.inputFloat(strings.label("lbl.animation_editor.scale_factor"), scaleFactor, 0.1f, 0.5f, "%.2f")
            Tooltips.always(strings.getString("lbl.animation_editor.scale_factor.tooltip"))
            ImGui.sameLine()
            if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.scale")), "btn.animation_editor.scale")) controller.scaleSelection(scaleFactor.get())
        }
        if (controller.selection.isNotEmpty()) {
            if (strings.tippedWith(ImGui.button(Icons.COPY), "btn.animation_editor.copy")) controller.copySelection()
            ImGui.sameLine()
            if (strings.tippedWith(ImGui.button(Icons.TRASH), "btn.animation_editor.delete_keys")) controller.deleteSelectedKeys()
            ImGui.sameLine()
        }
        ImGui.beginDisabled(!controller.canPaste)
        if (strings.tippedWith(ImGui.button(Icons.PASTE), "btn.animation_editor.paste")) controller.paste()
        ImGui.endDisabled()
        ImGui.separator()
        eventInspector(clip)
        ImGui.separator()
        warpInspector(clip)
        ImGui.separator()
        clipInspector(clip)
        cleanup.render(clip)
    }

    private fun keyInspector(clip: SkClip, ref: KeyRef) {
        val track = clip.track(ref.bone, ref.path) ?: return
        val k = track.keys.firstOrNull { abs(it.time - ref.time) < 1e-4f } ?: return
        if (editedKey != ref || !ImGui.isAnyItemActive()) {
            editedKey = ref
            keyFrameField.set(Math.round(ref.time * clip.fps))
            if (ref.path == AnimationPath.ROTATION) {
                val e = quatToEulerDeg(Quaternionf(k.value[0], k.value[1], k.value[2], k.value[3]))
                valueField[0] = e.x; valueField[1] = e.y; valueField[2] = e.z
            } else for (i in 0 until 3) valueField[i] = k.value[i]
        }
        ImGui.text("${ref.bone} ${PATH_LETTER.getValue(ref.path)}")
        ImGui.setNextItemWidth(120f)
        ImGui.inputInt(strings.label("lbl.animation_editor.key_frame"), keyFrameField)
        Tooltips.always(strings.getString("lbl.animation_editor.key_frame.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setKeyTime(ref, keyFrameField.get() / clip.fps)
        ImGui.setNextItemWidth(-1f)
        val valueKey = if (ref.path == AnimationPath.ROTATION) "lbl.animation_editor.key_rotation" else "lbl.animation_editor.key_value"
        ImGui.dragFloat3(strings.label(valueKey), valueField, if (ref.path == AnimationPath.ROTATION) 0.5f else 0.01f)
        Tooltips.always(strings.getString("$valueKey.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) {
            val v = if (ref.path == AnimationPath.ROTATION) {
                val q = eulerDegToQuat(Vector3f(valueField[0], valueField[1], valueField[2]))
                floatArrayOf(q.x, q.y, q.z, q.w)
            } else valueField.copyOf()
            controller.setKeyValue(ref, v)
        }
    }

    private fun eventInspector(clip: SkClip) {
        val selected = controller.selectedEvent?.let { clip.events.getOrNull(it) }
        ImGui.setNextItemWidth(140f)
        ImGui.inputTextWithHint("##anim_event_name", strings.getString("lbl.animation_editor.event_hint"), eventName)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.add_event")), "btn.animation_editor.add_event")) {
            controller.addEvent(eventName.get())
        }
        if (selected != null) {
            val index = controller.selectedEvent!!
            ImGui.text(strings.getString("lbl.animation_editor.event_at", selected.name, Math.round(selected.time * clip.fps)))
            if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.rename_event")), "btn.animation_editor.rename_event")) controller.renameEvent(index, eventName.get())
            ImGui.sameLine()
            if (strings.tippedWith(ImGui.button(Icons.TRASH), "btn.animation_editor.delete_event")) controller.deleteEvent(index)
        }
    }

    /** The selected warp window (ANI-47): name, frames, axes, delete, and the preview target the preview bends to. */
    private fun warpInspector(clip: SkClip) {
        val w = controller.selectedWarpWindow()
        if (w == null) {
            if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.warp.add")), "btn.animation_editor.warp.add")) controller.addWarpWindow()
            MImGui.textDisabled(strings.getString("lbl.animation_editor.warp.none"))
            return
        }
        if (editedWarp != w || !ImGui.isAnyItemActive()) {
            editedWarp = w
            warpName.set(w.name)
            warpStartField.set(Math.round(w.start * clip.fps))
            warpEndField.set(Math.round(w.end * clip.fps))
        }
        ImGui.text(strings.getString("lbl.animation_editor.warp.title", w.name))
        ImGui.setNextItemWidth(120f)
        ImGui.inputText("##anim_warp_name", warpName)
        Tooltips.always(strings.getString("lbl.animation_editor.warp.name.tooltip"))
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.warp.rename")), "btn.animation_editor.warp.rename")) controller.renameWarpWindow(w.name, warpName.get())
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button("${Icons.TRASH}##anim_warp_delete"), "btn.animation_editor.warp.delete.tooltip")) { controller.removeWarpWindow(w.name); return }
        ImGui.setNextItemWidth(100f)
        ImGui.inputInt(strings.label("lbl.animation_editor.warp.start"), warpStartField)
        Tooltips.always(strings.getString("lbl.animation_editor.warp.start.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setWarpRange(w.name, warpStartField.get() / clip.fps, w.end)
        ImGui.setNextItemWidth(100f)
        ImGui.inputInt(strings.label("lbl.animation_editor.warp.end"), warpEndField)
        Tooltips.always(strings.getString("lbl.animation_editor.warp.end.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setWarpRange(w.name, w.start, warpEndField.get() / clip.fps)
        fun axis(key: String, value: Boolean, next: (Boolean) -> Unit) {
            if (ImGui.checkbox(strings.label("lbl.animation_editor.warp.$key"), value)) next(!value)
            Tooltips.always(strings.getString("lbl.animation_editor.warp.$key.tooltip"))
        }
        axis("horizontal", w.horizontal) { controller.setWarpAxes(w.name, it, w.vertical, w.yaw) }
        axis("vertical", w.vertical) { controller.setWarpAxes(w.name, w.horizontal, it, w.yaw) }
        axis("yaw", w.yaw) { controller.setWarpAxes(w.name, w.horizontal, w.vertical, it) }
        val offset = floatArrayOf(controller.warpPreviewOffset.x, controller.warpPreviewOffset.y, controller.warpPreviewOffset.z)
        ImGui.setNextItemWidth(-1f)
        if (ImGui.dragFloat3(strings.label("lbl.animation_editor.warp.preview"), offset, 0.01f, -3f, 3f, "%.2f")) controller.warpPreviewOffset.set(offset[0], offset[1], offset[2])
        Tooltips.always(strings.getString("lbl.animation_editor.warp.preview.tooltip"))
        val turn = floatArrayOf(controller.warpPreviewTurn)
        ImGui.setNextItemWidth(120f)
        if (ImGui.sliderFloat(strings.label("lbl.animation_editor.warp.turn"), turn, -90f, 90f, "%.0f")) controller.warpPreviewTurn = turn[0]
        Tooltips.always(strings.getString("lbl.animation_editor.warp.turn.tooltip"))
        if (controller.warpPath()?.moves == false) MImGui.warningText(strings.getString("lbl.animation_editor.warp.no_root_motion"))
    }

    private fun clipInspector(clip: SkClip) {
        if (!ImGui.isAnyItemActive()) { durationField.set(clip.duration); fpsField.set(clip.fps) }
        ImGui.setNextItemWidth(100f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.duration"), durationField, 0.1f, 1f, "%.3f")
        Tooltips.always(strings.getString("lbl.animation_editor.duration.tooltip"))
        if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.retime")), "btn.animation_editor.retime")) controller.retimeClip(durationField.get())
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.animation_editor.trim")), "btn.animation_editor.trim")) controller.setDuration(durationField.get())
        ImGui.setNextItemWidth(100f)
        ImGui.inputFloat(strings.label("lbl.animation_editor.fps"), fpsField, 1f, 10f, "%.0f")
        Tooltips.always(strings.getString("lbl.animation_editor.fps.tooltip"))
        if (ImGui.isItemDeactivatedAfterEdit()) controller.setFps(fpsField.get())
    }


    private fun projectClips(): List<File> {
        val dir = projectManager.getProjectDirectory()?.let { File(it, "Assets") } ?: return emptyList()
        return dir.walkTopDown().filter { it.isFile && it.extension.equals(SKANIM_EXTENSION, ignoreCase = true) }.sortedBy { it.name.lowercase() }.take(500).toList()
    }

    private fun pickClip(): File? {
        val stack = MemoryStack.stackPush()
        try {
            val patterns = stack.mallocPointer(5)
            listOf("*.skanim", "*.glb", "*.gltf", "*.fbx", "*.dae").forEach { patterns.put(stack.UTF8(it)) }
            patterns.flip()
            val start = projectManager.getProjectDirectory()?.let { File(it, "Assets").absolutePath + File.separator } ?: ""
            val path = TinyFileDialogs.tinyfd_openFileDialog(strings.getString("dialog.animation_editor.open_title"), start, patterns,
                strings.getString("dialog.animation_editor.open_filter"), false)
            return path?.let(::File)
        } finally {
            stack.pop()
        }
    }

    private companion object {
        const val ROW_H = 20f
        /** Grab distance of a warp window's edge, in pixels. */
        const val EDGE = 5f
    }
}
