package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiHoveredFlags

internal class HierarchyRowDrop(private val find: (uId: Int) -> GameObject?) {
    enum class Zone { BEFORE, ON, AFTER }

    fun afterRowItem(row: GameObject, open: Boolean) {
        val dragged = ImGui.getDragDropPayload<Int>(PAYLOAD)?.let(find) ?: return
        if (dragged === row || dragged in row.ancestors()) return

        val padding = ImGui.getStyle().cellPadding.y
        val zone = zone(ImGui.getMousePosY(), ImGui.getItemRectMinY() - padding, ImGui.getItemRectMaxY() + padding)
        val beside = zone == Zone.BEFORE || zone == Zone.AFTER
        if (!beside || (row.parent as? Scene)?.prefabRoot === row) {
            dropOn(dragged, row)
        } else if (isPointedAt()) {
            dropBeside(dragged, row, zone == Zone.AFTER, open, padding)
        }
    }

    private fun isPointedAt(): Boolean =
        ImGui.isWindowHovered(ImGuiHoveredFlags.AllowWhenBlockedByActiveItem) &&
            ImGui.getMousePosX() in ImGui.getItemRectMinX()..ImGui.getItemRectMaxX()

    private fun dropOn(dragged: GameObject, row: GameObject) {
        if (!ImGui.beginDragDropTarget()) return
        if (ImGui.acceptDragDropPayload<Int>(PAYLOAD) != null) EditorViews.objects.reparent(dragged, row)
        ImGui.endDragDropTarget()
    }

    private fun dropBeside(dragged: GameObject, row: GameObject, below: Boolean, open: Boolean, padding: Float) {
        val firstChild = if (below && open) row.persistentChildren.firstOrNull() else null
        val y = if (below) ImGui.getItemRectMaxY() + padding else ImGui.getItemRectMinY() - padding
        val indent = if (firstChild != null) ImGui.getStyle().indentSpacing else 0f
        line(ImGui.getItemRectMinX() + indent, ImGui.getItemRectMaxX(), y)
        if (!ImGui.isMouseReleased(0)) return
        EditorViews.objects.reorder(dragged, firstChild ?: row, after = below && firstChild == null)
    }

    private fun line(left: Float, right: Float, y: Float) {
        val color = ImGui.getColorU32(ImGuiCol.DragDropTarget)
        val draw = ImGui.getForegroundDrawList()
        draw.addCircle(left + DOT, y, DOT, color, 0, THICKNESS)
        draw.addLine(left + 2 * DOT, y, right, y, color, THICKNESS)
    }

    companion object {
        const val PAYLOAD = "GAMEOBJECT_UID"
        private const val EDGE = 0.25f
        private const val DOT = 4f
        private const val THICKNESS = 2f

        fun zone(y: Float, top: Float, bottom: Float): Zone? = when {
            y < top || y >= bottom -> null
            y < top + (bottom - top) * EDGE -> Zone.BEFORE
            y >= bottom - (bottom - top) * EDGE -> Zone.AFTER
            else -> Zone.ON
        }
    }
}
