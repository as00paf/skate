package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.controllereditor.AnimatorWindowController
import com.pafoid.skate.editor.animation.controllereditor.ClipOption
import com.pafoid.skate.editor.animation.controllereditor.ClipSource
import com.pafoid.skate.editor.animation.controllereditor.ControllerGraphView
import com.pafoid.skate.editor.animation.controllereditor.ControllerGraphView.Companion.NODE_H
import com.pafoid.skate.editor.animation.controllereditor.ControllerGraphView.Companion.NODE_W
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.Animator
import imgui.ImDrawList
import imgui.ImGui
import imgui.flag.ImGuiButtonFlags
import imgui.flag.ImGuiDragDropFlags
import imgui.flag.ImGuiMouseButton
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private const val FLASH_SECONDS = 0.6f

/** The Animator window's state graph: pan, zoom, selection, box drags, making transitions, drops and its menus. */
class AnimatorCanvas(
    private val controller: AnimatorWindowController,
    private val strings: StringManager,
    private val projectManager: ProjectManager,
    private val ui: AnimatorUi,
) {
    private val view get() = controller.view

    private var pressNode: String? = null
    private var pressX = 0f
    private var pressY = 0f
    private var boxStart: Pair<Float, Float>? = null
    private var contextNode: String? = null
    private var contextArrow: ControllerGraphView.Arrow? = null
    private var contextAt = NodePos(0f, 0f)
    private var renaming: String? = null
    private var frameRequest = false
    private var canvasW = 640f
    private var canvasH = 360f


    /** Play mode: events flash on their state for a moment. */
    private val flashes = HashMap<String, Float>()

    fun requestFrame() { frameRequest = true }

    /** The canvas point at the centre of the visible graph. */
    fun centre() = view.toCanvas(canvasW / 2f, canvasH / 2f, 0f, 0f)

    fun render() {
        val asset = controller.asset ?: return
        val ox = ImGui.getCursorScreenPosX()
        val oy = ImGui.getCursorScreenPosY()
        canvasW = ImGui.getContentRegionAvailX().coerceAtLeast(50f)
        canvasH = ImGui.getContentRegionAvailY().coerceAtLeast(50f)
        if (frameRequest) { frameRequest = false; view.frameAll(controller.positions(), canvasW, canvasH) }

        ImGui.invisibleButton("##animator_canvas", canvasW, canvasH,
            ImGuiButtonFlags.MouseButtonLeft or ImGuiButtonFlags.MouseButtonRight or ImGuiButtonFlags.MouseButtonMiddle)
        val hovered = ImGui.isItemHovered()
        dropTarget(ox, oy)

        val positions = controller.positions()
        val arrows = controller.arrows()
        val io = ImGui.getIO()
        val mx = ImGui.getMousePosX()
        val my = ImGui.getMousePosY()
        val (cx, cy) = view.toCanvas(mx, my, ox, oy)
        val hoverNode = if (hovered) ControllerGraphView.nodeAt(positions, cx, cy) else null
        val hoverArrow = if (hovered && hoverNode == null) ControllerGraphView.arrowAt(arrows, cx, cy, 6f / view.zoom) else null

        if (hovered && io.mouseWheel != 0f) view.zoomAt(if (io.mouseWheel > 0f) 1.1f else 1f / 1.1f, mx, my, ox, oy)
        if (ImGui.isItemActive() && ImGui.isMouseDragging(ImGuiMouseButton.Middle, 0f)) view.panBy(io.mouseDeltaX, io.mouseDeltaY)

        if (hovered && ImGui.isMouseClicked(ImGuiMouseButton.Left)) leftClick(hoverNode, hoverArrow, cx, cy)
        if (hovered && hoverNode != null && hoverNode != ANY_STATE_NODE && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) {
            renaming = hoverNode
            pressNode = null
            ImGui.openPopup("##animator_rename")
        }
        pressNode?.let { node ->
            if (ImGui.isMouseDragging(ImGuiMouseButton.Left, 3f)) {
                if (!controller.dragging) controller.beginDrag(node)
                controller.dragTo(cx - pressX, cy - pressY)
            }
        }
        if (ImGui.isMouseReleased(ImGuiMouseButton.Left)) {
            if (controller.dragging) controller.endDrag()
            pressNode = null
            boxStart?.let { (bx, by) ->
                if (abs(cx - bx) > 3f || abs(cy - by) > 3f) controller.selectNodes(ControllerGraphView.nodesIn(positions, bx, by, cx, cy))
            }
            boxStart = null
        }
        if (hovered && ImGui.isMouseClicked(ImGuiMouseButton.Right)) {
            contextNode = hoverNode
            contextArrow = hoverArrow
            contextAt = NodePos(cx, cy)
            hoverNode?.let { if (it !in controller.selectedNodes) controller.select(it) }
            hoverArrow?.let { controller.selectTransition(it.indices.first()) }
            ImGui.openPopup("##animator_context")
        }

        draw(ox, oy, positions, arrows, hoverArrow, cx, cy)
        hoverArrow?.let { Tooltips.always(it.indices.joinToString("\n") { i -> ui.sentence(asset.transitions[i]) }) }
        if (hoverArrow == null && hoverNode == null && hovered && controller.transitions.connectFrom == null) {
            Tooltips.always(strings.getString("lbl.animator_window.canvas.tooltip"))
        }
        contextMenu()
        renamePopup()
    }

    private fun leftClick(node: String?, arrow: ControllerGraphView.Arrow?, cx: Float, cy: Float) {
        if (controller.transitions.connectFrom != null) {
            if (node != null) controller.transitions.connectTo(node) else controller.transitions.cancelConnect()
            return
        }
        when {
            node != null -> {
                if (ImGui.getIO().keyCtrl) controller.select(node, additive = true)
                else {
                    if (node !in controller.selectedNodes) controller.select(node)
                    pressNode = node
                    pressX = cx
                    pressY = cy
                }
            }
            arrow != null -> controller.selectTransition(arrow.indices.first())
            else -> {
                controller.clearSelection()
                boxStart = cx to cy
            }
        }
    }

    private fun dropTarget(ox: Float, oy: Float) {
        if (!ImGui.beginDragDropTarget()) return
        val (cx, cy) = view.toCanvas(ImGui.getMousePosX(), ImGui.getMousePosY(), ox, oy)
        val at = NodePos(cx - NODE_W / 2, cy - NODE_H / 2)
        ImGui.acceptDragDropPayload<Animation>("ANIMATION", ImGuiDragDropFlags.None)?.let { anim ->
            controller.addStateFromClip(optionFor(anim.name, anim.path), at)
        }
        ImGui.acceptDragDropPayload<String>("FILE_PATH", ImGuiDragDropFlags.None)?.let { path ->
            if (SkAnimFormat.isSkAnim(path)) {
                runCatching { SkAnimFormat.decode(File(path).readText()).name }.getOrNull()?.let { controller.addStateFromClip(optionFor(it, path), at) }
            }
        }
        ImGui.endDragDropTarget()
    }

    /** A clip dropped on the canvas: as the picker lists it, else a project file when it lies in the project. */
    private fun optionFor(name: String, path: String?): ClipOption {
        controller.clipOptions().firstOrNull { it.name == name }?.let { return it }
        val root = projectManager.getProjectDirectory()
        val rel = path?.let { AssetPaths.relativize(File(it).absolutePath, root) }?.takeIf { root != null && !AssetPaths.isAbsolute(it) }
        return if (rel != null) ClipOption(name, ClipSource.PROJECT, rel) else ClipOption(name, ClipSource.CHARACTER)
    }

    private fun draw(
        ox: Float, oy: Float, positions: Map<String, NodePos>, arrows: List<ControllerGraphView.Arrow>,
        hoverArrow: ControllerGraphView.Arrow?, mouseCx: Float, mouseCy: Float,
    ) {
        val asset = controller.asset ?: return
        val dl = ImGui.getWindowDrawList()
        dl.pushClipRect(ox, oy, ox + canvasW, oy + canvasH, true)
        dl.addRectFilled(ox, oy, ox + canvasW, oy + canvasH, ImGui.getColorU32(0.13f, 0.13f, 0.15f, 1f))
        val zoom = view.zoom
        fun sx(x: Float) = ox + (x - view.panX) * zoom
        fun sy(y: Float) = oy + (y - view.panY) * zoom

        val step = 50f
        val grid = ImGui.getColorU32(1f, 1f, 1f, 0.05f)
        var gx = floor(view.panX / step) * step
        while (sx(gx) < ox + canvasW) { dl.addLine(sx(gx), oy, sx(gx), oy + canvasH, grid); gx += step }
        var gy = floor(view.panY / step) * step
        while (sy(gy) < oy + canvasH) { dl.addLine(ox, sy(gy), ox + canvasW, sy(gy), grid); gy += step }

        val live = controller.graphMachine // EDT-169: the shown layer's machine when a layer is shown
        updateFlashes(live)

        val selected = controller.selectedTransition
        for (a in arrows) {
            val isSelected = selected != null && selected in a.indices
            val color = when {
                isSelected -> ImGui.getColorU32(1f, 0.75f, 0.2f, 1f)
                a === hoverArrow -> ImGui.getColorU32(0.95f, 0.95f, 0.95f, 1f)
                else -> ImGui.getColorU32(0.7f, 0.72f, 0.78f, 1f)
            }
            arrow(dl, sx(a.x0), sy(a.y0), sx(a.x1), sy(a.y1), color, if (isSelected) 3f else 2f)
            if (a.indices.size > 1) {
                val mx = (sx(a.x0) + sx(a.x1)) / 2f
                val my = (sy(a.y0) + sy(a.y1)) / 2f
                dl.addCircleFilled(mx, my, 8f, ImGui.getColorU32(0.25f, 0.25f, 0.3f, 1f))
                dl.addText(mx - 4f, my - 7f, color, a.indices.size.toString())
            }
            if (live != null && live.nextState == a.to && (a.from == live.currentState || a.from == ANY_STATE_NODE)) {
                val t = live.fadeProgress
                dl.addLine(sx(a.x0), sy(a.y0), sx(a.x0) + (sx(a.x1) - sx(a.x0)) * t, sy(a.y0) + (sy(a.y1) - sy(a.y0)) * t, ImGui.getColorU32(0.3f, 0.9f, 0.4f, 1f), 4f)
            }
        }

        controller.transitions.connectFrom?.let { from ->
            positions[from]?.let { p ->
                arrow(dl, sx(p.x + NODE_W / 2), sy(p.y + NODE_H / 2), sx(mouseCx), sy(mouseCy), ImGui.getColorU32(1f, 0.75f, 0.2f, 1f), 2f)
            }
        }

        val states = asset.states.associateBy { it.name }
        for ((name, p) in positions) {
            val x0 = sx(p.x); val y0 = sy(p.y); val x1 = sx(p.x + NODE_W); val y1 = sy(p.y + NODE_H)
            val any = name == ANY_STATE_NODE
            val isActive = live?.currentState == name
            val fill = when {
                isActive -> ImGui.getColorU32(0.2f, 0.45f, 0.25f, 1f)
                any -> ImGui.getColorU32(0.3f, 0.25f, 0.4f, 1f)
                name == asset.defaultState -> ImGui.getColorU32(0.35f, 0.3f, 0.18f, 1f)
                else -> ImGui.getColorU32(0.24f, 0.26f, 0.3f, 1f)
            }
            dl.addRectFilled(x0, y0, x1, y1, fill, 6f * zoom)
            val border = if (name in controller.selectedNodes) ImGui.getColorU32(1f, 0.75f, 0.2f, 1f) else ImGui.getColorU32(0.5f, 0.52f, 0.58f, 1f)
            dl.addRect(x0, y0, x1, y1, border, 6f * zoom, 0, if (name in controller.selectedNodes) 2.5f else 1f)
            val label = (if (name == asset.defaultState) "${Icons.PLAY} " else "") +
                if (any) strings.getString("lbl.animator_window.any_state") else name
            val tw = ImGui.calcTextSize(label).x
            dl.pushClipRect(x0 + 2f, y0, x1 - 2f, y1, true)
            dl.addText((x0 + x1) / 2f - tw / 2f, (y0 + y1) / 2f - ImGui.getTextLineHeight() / 2f, ImGui.getColorU32(0.95f, 0.95f, 0.95f, 1f), label)
            dl.popClipRect()
            if (states[name]?.motion?.isEmpty() == true) dl.addCircleFilled(x1 - 7f, y0 + 7f, 4f, ImGui.getColorU32(1f, 0.6f, 0.1f, 1f))
            if (isActive) {
                dl.addRectFilled(x0 + 4f, y1 - 5f, x0 + 4f + (x1 - x0 - 8f) * live!!.normalizedTime, y1 - 2f, ImGui.getColorU32(0.4f, 1f, 0.5f, 1f))
            }
            flashes[name]?.let { f -> dl.addRect(x0 - 3f, y0 - 3f, x1 + 3f, y1 + 3f, ImGui.getColorU32(0.4f, 0.8f, 1f, f / FLASH_SECONDS), 8f * zoom, 0, 3f) }
        }

        boxStart?.let { (bx, by) ->
            dl.addRect(sx(bx), sy(by), sx(mouseCx), sy(mouseCy), ImGui.getColorU32(0.4f, 0.7f, 1f, 0.9f))
            dl.addRectFilled(sx(bx), sy(by), sx(mouseCx), sy(mouseCy), ImGui.getColorU32(0.4f, 0.7f, 1f, 0.15f))
        }
        if (controller.transitions.connectFrom != null) {
            dl.addText(ox + 8f, oy + 6f, ImGui.getColorU32(1f, 0.8f, 0.3f, 1f), strings.getString("lbl.animator_window.connecting"))
        }
        dl.popClipRect()
    }

    private fun arrow(dl: ImDrawList, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, thickness: Float) {
        dl.addLine(x0, y0, x1, y1, color, thickness)
        val angle = atan2(y1 - y0, x1 - x0)
        val size = 9f
        dl.addTriangleFilled(
            x1, y1,
            x1 - size * cos(angle - 0.45f), y1 - size * sin(angle - 0.45f),
            x1 - size * cos(angle + 0.45f), y1 - size * sin(angle + 0.45f),
            color,
        )
    }

    private fun updateFlashes(live: AnimationStateMachine?) {
        val dt = ImGui.getIO().deltaTime
        val it = flashes.entries.iterator()
        while (it.hasNext()) { val e = it.next(); e.setValue(e.value - dt); if (e.value <= 0f) it.remove() }
        live?.firedEvents?.forEach { flashes[it.state] = FLASH_SECONDS }
    }

    private fun contextMenu() {
        if (!ImGui.beginPopup("##animator_context")) return
        val doc = controller.document ?: run { ImGui.endPopup(); return }
        val asset = doc.asset
        val node = contextNode
        val arrow = contextArrow
        ImGui.beginDisabled(doc.readOnly)
        when {
            node != null -> {
                if (menu("menu.animator_window.make_transition")) controller.transitions.startConnect(node)
                if (ImGui.beginMenu(strings.label("menu.animator_window.request_transition"))) {
                    for (s in asset.states) if (s.name != node && ImGui.menuItem("${s.name}###req:${s.name}")) controller.transitions.addRequest(node, s.name)
                    ImGui.endMenu()
                }
                Tooltips.always(strings.getString("menu.animator_window.request_transition.tooltip"))
                if (node != ANY_STATE_NODE) {
                    ImGui.separator()
                    if (menu("menu.animator_window.set_default")) controller.setDefault(node)
                    if (menu("menu.animator_window.rename")) { renaming = node; ImGui.closeCurrentPopup(); ImGui.endDisabled(); ImGui.endPopup(); ImGui.openPopup("##animator_rename"); return }
                    if (menu("menu.animator_window.duplicate")) controller.duplicateSelection()
                    if (menu("menu.animator_window.duplicate_with_transitions")) controller.duplicateSelection(withTransitions = true)
                    if (menu("menu.animator_window.copy")) controller.copySelection()
                }
                ImGui.separator()
                if (menu("menu.animator_window.delete")) controller.deleteSelection()
            }
            arrow != null -> {
                if (menu("menu.animator_window.delete_transition")) controller.deleteSelection()
            }
            else -> {
                if (menu("menu.animator_window.add_state")) controller.addState(NodePos(contextAt.x - NODE_W / 2, contextAt.y - NODE_H / 2))
                ImGui.beginDisabled(!controller.canPaste)
                if (menu("menu.animator_window.paste")) controller.paste()
                ImGui.endDisabled()
                if (asset.transitions.none { it.from == null } && ImGui.beginMenu(strings.label("menu.animator_window.any_state_transition"))) {
                    for (s in asset.states) if (ImGui.menuItem("${s.name}###anyreq:${s.name}")) controller.transitions.addRequest(ANY_STATE_NODE, s.name)
                    ImGui.endMenu()
                }
                Tooltips.always(strings.getString("menu.animator_window.any_state_transition.tooltip"))
            }
        }
        ImGui.endDisabled()
        ImGui.separator()
        if (menu("menu.animator_window.frame_all")) frameRequest = true
        ImGui.endPopup()
    }

    private fun menu(key: String): Boolean = strings.tipped(ImGui.menuItem(strings.getString(key)), key)

    private fun renamePopup() {
        if (!ImGui.beginPopup("##animator_rename")) return
        val node = renaming
        if (node == null) { ImGui.closeCurrentPopup(); ImGui.endPopup(); return }
        if (ImGui.isWindowAppearing()) ImGui.setKeyboardFocusHere()
        ImGui.setNextItemWidth(ui.em(12f))
        ui.textCommit("rename:$node", strings.label("lbl.animator_window.name"), node)?.let {
            controller.renameState(node, it)
            renaming = null
            ImGui.closeCurrentPopup()
        }
        ImGui.endPopup()
    }
}
