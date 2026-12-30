package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorWiring
import com.pafoid.skate.editor.animation.clipeditor.widestFrameNumber
import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.SaveKey
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.WindowKeys
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.SKANIM_EXTENSION
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiTabItemFlags
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImString
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File
import kotlin.math.abs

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
    private val ui = AnimatorUi(strings)
    private val curveEditor = AnimationCurveEditor(controller, strings, clipTimeline, ui)
    private val ikCurveEditor = AnimationIkCurveEditor(controller, strings, clipTimeline, ui)
    private val clipInspector = AnimationClipInspector(controller, strings, ui)
    private val posePreview = AnimationPosePreview(engine, controller, strings, ui)
    private val filter = ImString(128)
    private var boxStart: FloatArray? = null
    private var keyDragStartX = 0f
    private var eventDragging = false
    private var warpDragging = false
    private var warpPressX = 0f

    private enum class SheetTab { DOPE, CURVES, IK }

    private var requestedTab: SheetTab? = null
    private var shownTab = SheetTab.DOPE
    private var previewShown = true

    fun showCurves(curves: Boolean = true) { requestedTab = if (curves) SheetTab.CURVES else SheetTab.DOPE }

    fun showIkWeights() { requestedTab = SheetTab.IK }

    override fun imgui() {
        if (beginWindow(strings, ImGuiWindowFlags.NoScrollbar)) {
            controller.refresh()
            controller.tick(ImGui.getIO().deltaTime)
            header(strings) { toolbar() }
            controller.error?.let { MImGui.errorText(strings.getString("lbl.animation_editor.error", it)) }
            val clip = controller.clip
            if (clip == null) {
                MImGui.textDisabled(strings.getString("lbl.animation_editor.no_clip"))
            } else {
                shortcuts()
                saveKey()
                panels(clip)
            }
        }
        ImGui.end()
    }

    private fun panels(clip: SkClip) {
        val width = ImGui.getContentRegionAvailX()
        val layout = AnimationEditorLayout.of(width, ImGui.getContentRegionAvailY(), previewShown)
        val flags = ImGuiWindowFlags.NoScrollbar
        if (ImGui.beginChild("##anim_sheet", layout.sheetWidth, layout.sheetHeight, false, flags)) sheet(clip)
        ImGui.endChild()
        if (layout.placement == PreviewPlacement.BESIDE) {
            ImGui.sameLine(0f, AnimationEditorLayout.GAP)
            preview(layout)
        }
        ImGui.sameLine(0f, AnimationEditorLayout.GAP)
        if (ImGui.beginChild("##anim_inspector", AnimationEditorLayout.INSPECTOR_W, layout.sheetHeight, true)) {
            clipInspector.render(clip)
        }
        ImGui.endChild()
        if (layout.placement == PreviewPlacement.BELOW) preview(layout)
    }

    private fun preview(layout: AnimationEditorLayout) {
        val flags = ImGuiWindowFlags.NoScrollbar or ImGuiWindowFlags.NoScrollWithMouse
        if (ImGui.beginChild("##anim_preview", layout.previewWidth, layout.previewHeight, true, flags)) {
            posePreview.render()
        }
        ImGui.endChild()
    }

    private fun sheet(clip: SkClip) {
        val tabsY = ImGui.getCursorScreenPosY()
        var tabsEndX = ImGui.getCursorScreenPosX()
        if (ImGui.beginTabBar("##anim_sheet_tabs")) {
            tab(SheetTab.DOPE, strings.label("lbl.animation_editor.tab_dope"))
            tab(SheetTab.CURVES, strings.label("lbl.animation_editor.tab_curves"))
            tab(SheetTab.IK, strings.label("lbl.animation_editor.tab_ik"))
            requestedTab = null
            previewToggle()
            tabsEndX = ImGui.getItemRectMaxX()
            ImGui.endTabBar()
        }
        when (shownTab) {
            SheetTab.DOPE -> {
                dopeTools(tabsEndX, tabsY)
                dopeSheet(clip)
            }
            SheetTab.CURVES -> curveEditor.render(clip)
            SheetTab.IK -> ikCurveEditor.render(clip)
        }
    }

    private fun tab(tab: SheetTab, label: String) {
        if (ImGui.beginTabItem(label, if (requestedTab == tab) ImGuiTabItemFlags.SetSelected else 0)) {
            shownTab = tab
            ImGui.endTabItem()
        }
    }

    private fun previewToggle() {
        val icon = if (previewShown) Icons.EYE else Icons.EYE_SLASH
        val key = if (previewShown) "btn.animation_editor.hide_preview" else "btn.animation_editor.show_preview"
        val flags = ImGuiTabItemFlags.Trailing or ImGuiTabItemFlags.NoTooltip
        val clicked = ImGui.tabItemButton("$icon###anim_preview_toggle", flags)
        if (strings.tippedWith(clicked, key)) previewShown = !previewShown
    }

    private fun toolbar() {
        val clip = controller.clip
        val doc = controller.document
        val current = doc?.let { (if (it.dirty) "* " else "") + it.file.name } ?: strings.getString("lbl.animation_editor.choose_clip")
        val clipLabel = labelIf(ImGui.getContentRegionAvailX() >= WIDE_TOOLBAR, "lbl.animation_editor.clip")
        ImGui.setNextItemWidth(200f)
        if (ImGui.beginCombo(clipLabel, current)) {
            val clips = projectClips()
            if (clips.isEmpty()) MImGui.textDisabled(strings.getString("lbl.animation_editor.no_project_clips"))
            for (f in clips) if (ImGui.selectable(f.name, f.absolutePath == doc?.file?.path)) controller.open(f)
            ImGui.endCombo()
        }
        Tooltips.text(strings.getString("lbl.animation_editor.clip.tooltip"))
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
        Tooltips.text(strings.getString("lbl.animation_editor.loop.tooltip"))
        ImGui.sameLine()
        if (ImGui.checkbox(strings.label("lbl.animation_editor.snap"), controller.snap)) controller.snap = !controller.snap
        Tooltips.text(strings.getString("lbl.animation_editor.snap.tooltip"))
        ImGui.sameLine()
        ImGui.setNextItemWidth(90f)
        val speed = floatArrayOf(controller.speed)
        if (ImGui.sliderFloat(strings.label("lbl.animation_editor.speed"), speed, 0.1f, 2f, "%.2fx")) controller.speed = speed[0]
        Tooltips.text(strings.getString("lbl.animation_editor.speed.tooltip"))
        ImGui.sameLine()
        val rigRoom = ImGui.getContentRegionAvailX()
        val rigTextWidth = ImGui.calcTextSize(strings.getString("lbl.animation_editor.rig")).x
        val rigFits = rigRoom >= RIG_W + rigTextWidth + ImGui.getStyle().itemInnerSpacingX
        val rigLabel = labelIf(rigFits, "lbl.animation_editor.rig")
        ImGui.setNextItemWidth(rigRoom.coerceIn(1f, RIG_W))
        val rigs = TargetRig.entries
        val rigKeys = mapOf(TargetRig.SKATER to "lbl.mocap.target.skater", TargetRig.SELECTED to "lbl.mocap.target.selected")
        if (ImGui.beginCombo(rigLabel, strings.getString(rigKeys.getValue(controller.rig)))) {
            for (r in rigs) if (ImGui.selectable(strings.getString(rigKeys.getValue(r)), r == controller.rig)) controller.rig = r
            ImGui.endCombo()
        }
        Tooltips.text(strings.getString("lbl.animation_editor.rig.tooltip"))
    }

    private fun labelIf(shown: Boolean, key: String) = if (shown) strings.label(key) else "###$key"

    private var frameLabelWidth = 0f
    private var frameLabelFor: Any? = null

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

    private fun dopeTools(tabsEndX: Float, tabsY: Float) {
        val keyBones = strings.getString("btn.animation_editor.key_bones")
        val spacing = ImGui.getStyle().itemSpacingX
        val buttons = ui.buttonWidth(keyBones) + ui.buttonWidth(Icons.EXPAND) + spacing * 2f
        val room = ui.rowRight() - tabsEndX - spacing * 2f - buttons
        val belowX = ImGui.getCursorScreenPosX()
        val belowY = ImGui.getCursorScreenPosY()
        val besideTabs = room >= MIN_FILTER_W
        if (besideTabs) ImGui.setCursorScreenPos(tabsEndX + spacing * 2f, tabsY)
        ImGui.setNextItemWidth(if (besideTabs) room.coerceAtMost(NAME_W) else NAME_W - spacing)
        ImGui.inputTextWithHint("##anim_filter", strings.getString("lbl.animation_editor.filter_hint"), filter)
        ImGui.sameLine()
        keyBonesButton(keyBones)
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.EXPAND), "btn.animation_editor.fit")) clipTimeline.refit()
        if (besideTabs) ImGui.setCursorScreenPos(belowX, belowY)
    }

    private fun keyBonesButton(label: String) {
        val noBone = controller.selectedBones.isEmpty()
        ImGui.beginDisabled(noBone)
        val clicked = ImGui.button(label)
        ImGui.endDisabled()
        UiProbe.item("btn.animation_editor.key_bones", label)
        val tooltip = if (noBone) "btn.animation_editor.key_bones.no_bone" else "btn.animation_editor.key_bones.tooltip"
        Tooltips.text(strings.getString(tooltip))
        if (clicked) controller.keySelectedBones()
    }

    private fun dopeSheet(clip: SkClip) {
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
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) {
                controller.dragEventTo(clipTimeline.timeline.xToTime(mouseX, keysX))
            } else { controller.endDrag(); eventDragging = false }
        }

        warpRow(clip, x0, evY + ROW_H, width, keysX, keysW, mouseX)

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
        val px = clipTimeline.timeline.timeToX(controller.time, keysX)
        if (px >= keysX && px <= keysX + keysW) {
            draw.addLine(px, y0, px, y0 + ImGui.getWindowHeight(), ImGui.getColorU32(1f, 0.3f, 0.3f, 1f), 1.5f)
        }
    }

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
        if (hovered && hit == null) Tooltips.text(strings.getString("lbl.animation_editor.warps.tooltip"))
        if (ImGui.isItemActivated()) {
            val t = timeline.xToTime(mouseX, keysX)
            val (w, mode) = hit ?: (null to AnimationEditorController.WarpDragMode.CREATE)
            controller.beginWarpDrag(mode, t, w?.name)
            warpDragging = true
            warpPressX = mouseX
        }
        if (warpDragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) {
                controller.dragWarpTo(timeline.xToTime(mouseX, keysX))
            } else {
                val click = abs(mouseX - warpPressX) < 3f
                val created = controller.selectedWarp
                controller.endDrag()
                warpDragging = false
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
                    if (ctrl || shift) {
                        controller.selectKey(hitKey, additive = true)
                    } else if (hitKey !in controller.selection) {
                        controller.selectKey(hitKey)
                    } else {
                        controller.seekToKey(hitKey)
                    }
                    controller.beginKeyDrag()
                    keyDragStartX = mouseX
                }
                hitRow >= 0 && mouseX < keysX -> controller.selectBone(rows[hitRow].bone, additive = ctrl)
                else -> boxStart = floatArrayOf(mouseX, mouseY)
            }
        }
        if (controller.dragging && !eventDragging && !warpDragging) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Left)) {
                controller.dragKeys((mouseX - keyDragStartX) / clipTimeline.timeline.pxPerSecond)
            } else {
                controller.endDrag()
            }
        }
        val box = boxStart
        if (box != null && !ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            boxStart = null
            if (abs(mouseX - box[0]) < 3f && abs(mouseY - box[1]) < 3f) {
                controller.clickEmptyAt(clipTimeline.timeline.xToTime(mouseX, keysX), keepKeys = ctrl)
            } else {
                val r0 = ((minOf(box[1], mouseY) - top) / ROW_H).toInt().coerceAtLeast(0)
                val r1 = ((maxOf(box[1], mouseY) - top) / ROW_H).toInt().coerceAtMost(rows.size - 1)
                val tracks = if (r0 <= r1) rows.subList(r0, r1 + 1).map { it.bone to it.path } else emptyList()
                controller.selectBox(tracks, clipTimeline.timeline.xToTime(box[0], keysX), clipTimeline.timeline.xToTime(mouseX, keysX), additive = ctrl)
            }
        }
        if (hovered && hitKey != null) Tooltips.always(strings.getString("lbl.animation_editor.key_tooltip", hitKey.bone, PATH_LETTER.getValue(hitKey.path), Math.round(hitKey.time * clip.fps)))
    }

    private fun deleteSelection() {
        val warp = controller.selectedWarp
        val event = controller.selectedEvent
        when {
            warp != null -> controller.removeWarpWindow(warp)
            event != null -> controller.deleteEvent(event)
            else -> controller.deleteSelectedKeys()
        }
    }

    private fun saveKey() {
        if (SaveKey.pressedInWindow() && controller.document?.dirty == true) controller.save()
    }

    private fun shortcuts() {
        if (!ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows) || ImGui.getIO().wantTextInput) return
        val ctrl = ImGui.getIO().keyCtrl
        when {
            WindowKeys.pressed(ImGuiKey.Delete) -> deleteSelection()
            ctrl && WindowKeys.pressed(ImGuiKey.C) -> controller.copySelection()
            ctrl && WindowKeys.pressed(ImGuiKey.X) -> controller.cutSelection()
            ctrl && WindowKeys.pressed(ImGuiKey.V) -> controller.paste()
            ctrl && WindowKeys.pressed(ImGuiKey.A) -> controller.selectAllKeys()
            WindowKeys.pressed(ImGuiKey.K) -> controller.keySelectedBones()
            WindowKeys.pressed(ImGuiKey.Space) -> controller.togglePlay()
            WindowKeys.pressed(ImGuiKey.LeftArrow) -> controller.stepFrames(-1)
            WindowKeys.pressed(ImGuiKey.RightArrow) -> controller.stepFrames(1)
            WindowKeys.pressed(ImGuiKey.Home) -> controller.toStart()
            WindowKeys.pressed(ImGuiKey.End) -> controller.toEnd()
            WindowKeys.pressed(ImGuiKey.Escape) -> escape()
        }
    }

    private fun escape() {
        if (controller.dragging || boxStart != null) {
            controller.cancelDrag()
            boxStart = null
        } else {
            controller.clearSelection()
        }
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

        const val EDGE = 5f

        const val WIDE_TOOLBAR = 1150f

        const val RIG_W = 130f

        const val MIN_FILTER_W = 110f
    }
}
