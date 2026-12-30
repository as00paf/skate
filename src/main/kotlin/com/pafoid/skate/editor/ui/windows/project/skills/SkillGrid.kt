package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillNodeState
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.stateOf
import imgui.ImDrawList
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiMouseButton
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

sealed interface SkillGridEvent {
    data class Select(val skill: String) : SkillGridEvent
    data class Move(val skill: String, val to: SkillCell) : SkillGridEvent
    data class Add(val at: SkillCell) : SkillGridEvent
}

class SkillGrid(private val strings: StringManager) {
    private class Node(val skill: SkillDefinition, var x: Float, var y: Float)

    private class Canvas(val service: SkillService, val profile: String) {
        val metrics = SkillGridMetrics(
            ImGui.getFontSize().toFloat(),
            service.set.skills.maxOfOrNull { ImGui.calcTextSize(it.id).x } ?: 0f,
        )
        val originX = ImGui.getCursorScreenPosX()
        val originY = ImGui.getCursorScreenPosY()
        val draw: ImDrawList = ImGui.getWindowDrawList()

        fun nodes(tree: String) = service.set.skills.filter { it.tree == tree }
            .map { Node(it, originX + metrics.x(it.column), originY + metrics.y(it.row)) }

        fun cellUnderMouse() = metrics.cellAt(ImGui.getMousePosX() - originX, ImGui.getMousePosY() - originY)
    }

    private var dragged: String? = null
    private var dragX = 0f
    private var dragY = 0f

    fun draw(service: SkillService, profile: String, tree: String, selected: String?): SkillGridEvent? {
        val canvas = Canvas(service, profile)
        val metrics = canvas.metrics
        val nodes = canvas.nodes(tree)
        val columns = metrics.columns(nodes.maxOfOrNull { it.skill.column + 1 } ?: 0, ImGui.getContentRegionAvailX())
        val rows = metrics.rows(nodes.maxOfOrNull { it.skill.row + 1 } ?: 0, ImGui.getContentRegionAvailY())
        ImGui.dummy(metrics.width(columns), metrics.height(rows))
        val canvasHovered = ImGui.isItemHovered()

        var event: SkillGridEvent? = null
        nodes.forEach { node -> input(canvas, node)?.let { event = it } }
        if (nodes.none { it.skill.id == dragged }) dragged = null

        cells(canvas, columns, rows)
        links(canvas, nodes)
        nodes.sortedBy { it.skill.id == dragged }.forEach { node(canvas, it, it.skill.id == selected) }

        val overNode = nodes.any {
            ImGui.isMouseHoveringRect(it.x, it.y, it.x + metrics.nodeWidth, it.y + metrics.nodeHeight)
        }
        if (canvasHovered && !overNode && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) {
            event = SkillGridEvent.Add(canvas.cellUnderMouse())
        }
        return event
    }

    private fun input(canvas: Canvas, node: Node): SkillGridEvent? {
        val id = node.skill.id
        val metrics = canvas.metrics
        ImGui.setCursorScreenPos(node.x, node.y)
        val clicked = ImGui.invisibleButton("node_$id", metrics.nodeWidth, metrics.nodeHeight)
        UiProbe.item("skill_$id", id, value = canvas.service.stateOf(canvas.profile, id).name.lowercase())
        if (ImGui.isItemActive() && ImGui.isMouseDragging(ImGuiMouseButton.Left)) {
            dragged = id
            dragX = ImGui.getMouseDragDeltaX()
            dragY = ImGui.getMouseDragDeltaY()
        }
        if (dragged != id) {
            tooltip(canvas, id)
            return if (clicked) SkillGridEvent.Select(id) else null
        }
        node.x += dragX
        node.y += dragY
        val dropped = ImGui.isItemDeactivated()
        if (dropped) dragged = null
        val cell = metrics.cellOfNode(node.x - canvas.originX, node.y - canvas.originY)
        return if (dropped) SkillGridEvent.Move(id, cell) else null
    }

    private fun tooltip(canvas: Canvas, id: String) {
        if (!ImGui.isItemHovered()) return
        val status = strings.getString(statusKey(canvas.service.canUnlock(canvas.profile, id)))
        Tooltips.text("$id\n$status\n${strings.getString("skill_editor.node.hint")}")
    }

    private fun cells(canvas: Canvas, columns: Int, rows: Int) {
        val color = ImGui.getColorU32(ImGuiCol.Border)
        val metrics = canvas.metrics
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val x = canvas.originX + metrics.x(column)
                val y = canvas.originY + metrics.y(row)
                canvas.draw.addRect(x, y, x + metrics.nodeWidth, y + metrics.nodeHeight, color, ROUNDING)
            }
        }
    }

    private fun links(canvas: Canvas, nodes: List<Node>) {
        val byId = nodes.associateBy { it.skill.id }
        for (node in nodes) {
            node.skill.excludes.mapNotNull(byId::get).forEach { line(canvas, it, node, EXCLUDES) }
            node.skill.requires.mapNotNull { byId[it.skill] }.forEach {
                line(canvas, it, node, REQUIRES)
                arrow(canvas, it, node)
            }
        }
    }

    private fun line(canvas: Canvas, from: Node, to: Node, color: Rgb) {
        val halfWidth = canvas.metrics.nodeWidth / 2
        val halfHeight = canvas.metrics.nodeHeight / 2
        canvas.draw.addLine(
            from.x + halfWidth, from.y + halfHeight, to.x + halfWidth, to.y + halfHeight,
            color.packed(), LINK_THICKNESS,
        )
    }

    private fun arrow(canvas: Canvas, from: Node, to: Node) {
        val angle = atan2(to.y - from.y, to.x - from.x)
        val size = canvas.metrics.nodeHeight * ARROW_SCALE
        val tipX = (from.x + to.x + canvas.metrics.nodeWidth) / 2 + cos(angle) * size / 2
        val tipY = (from.y + to.y + canvas.metrics.nodeHeight) / 2 + sin(angle) * size / 2
        canvas.draw.addTriangleFilled(
            tipX, tipY,
            tipX - size * cos(angle - ARROW_SPREAD), tipY - size * sin(angle - ARROW_SPREAD),
            tipX - size * cos(angle + ARROW_SPREAD), tipY - size * sin(angle + ARROW_SPREAD),
            REQUIRES.packed(),
        )
    }

    private fun node(canvas: Canvas, node: Node, selected: Boolean) {
        val draw = canvas.draw
        val skill = node.skill
        val right = node.x + canvas.metrics.nodeWidth
        val bottom = node.y + canvas.metrics.nodeHeight
        val state = canvas.service.stateOf(canvas.profile, skill.id)
        draw.addRectFilled(node.x, node.y, right, bottom, FILLS.getValue(state).packed(), ROUNDING)
        val outline = if (selected) SELECTED else OUTLINE
        draw.addRect(node.x, node.y, right, bottom, outline.packed(), ROUNDING, 0, if (selected) 3f else 1f)
        val padding = ImGui.getStyle().framePaddingX
        val lineHeight = ImGui.getTextLineHeight()
        val top = node.y + (canvas.metrics.nodeHeight - lineHeight * 2) / 2
        val status = strings.getString(
            "skill_editor.node.status", canvas.service.progress(canvas.profile).rank(skill.id), skill.maxRank,
            strings.getString("skill_editor.state.${state.name.lowercase()}"),
        )
        draw.pushClipRect(node.x + padding, node.y, right - padding, bottom, true)
        draw.addText(node.x + padding, top, TEXT.packed(), skill.id)
        draw.addText(node.x + padding, top + lineHeight, MUTED_TEXT.packed(), status)
        draw.popClipRect()
    }

    private class Rgb(val r: Float, val g: Float, val b: Float) {
        fun packed() = ImGui.getColorU32(r, g, b, 1f)
    }

    private companion object {
        const val ROUNDING = 4f
        const val LINK_THICKNESS = 2f
        const val ARROW_SCALE = 0.28f
        const val ARROW_SPREAD = 0.45f

        val REQUIRES = Rgb(0.62f, 0.66f, 0.74f)
        val EXCLUDES = Rgb(0.8f, 0.3f, 0.28f)
        val SELECTED = Rgb(1f, 0.75f, 0.2f)
        val OUTLINE = Rgb(0.5f, 0.52f, 0.58f)
        val TEXT = Rgb(0.96f, 0.96f, 0.96f)
        val MUTED_TEXT = Rgb(0.8f, 0.82f, 0.86f)
        val FILLS = mapOf(
            SkillNodeState.LOCKED to Rgb(0.24f, 0.26f, 0.3f),
            SkillNodeState.AVAILABLE to Rgb(0.16f, 0.32f, 0.5f),
            SkillNodeState.UNLOCKED to Rgb(0.16f, 0.38f, 0.34f),
            SkillNodeState.MAXED to Rgb(0.18f, 0.44f, 0.24f),
        )
    }
}
