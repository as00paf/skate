package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiDir
import imgui.type.ImString
import java.util.ArrayList

object StringListEdit {
    fun add(list: List<String>, value: String = ""): List<String> = list + value

    fun remove(list: List<String>, index: Int): List<String> =
        if (index !in list.indices) list else list.filterIndexed { i, _ -> i != index }

    fun move(list: List<String>, from: Int, to: Int): List<String> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun set(list: List<String>, index: Int, value: String): List<String> =
        if (index !in list.indices || list[index] == value) list else list.toMutableList().apply { this[index] = value }

    /**
     * Writes [new] back: a mutable [current] is refilled in place (code holding the list sees the change, and a `val`
     * field keeps working); a read-only one is replaced through [set].
     */
    @Suppress("UNCHECKED_CAST")
    fun apply(current: Any?, new: List<String>, set: (List<String>) -> Unit) {
        if (current is ArrayList<*>) (current as ArrayList<String>).apply { clear(); addAll(new) }
        else set(ArrayList(new))
    }
}

/**
 * The inspector widget for a `List<String>` field: a collapsible header with the count, then one row per item with move
 * up, move down, remove and a text box, and an add button.
 */
object StringListEditor {
    internal val lastRects = LinkedHashMap<String, FloatArray>()

    private fun record(key: String) {
        lastRects[key] = floatArrayOf(ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY())
    }

    fun interface ItemPicker {
        fun draw(id: String, index: Int, value: String, onPick: (String) -> Unit)
    }

    fun draw(
        engine: Engine, id: String, label: String, tooltipKey: String?, items: List<String>, picker: ItemPicker? = null,
    ): List<String>? {
        val strings = engine.stringManager
        val room = ImGui.getContentRegionAvailX() - ImGui.getTreeNodeToLabelSpacing()
        val open = ImGui.treeNode("${InspectorLayout.fit("$label (${items.size})", room) { ImGui.calcTextSize(it).x }}###$id")
        record("$id.header")
        tooltipKey?.let { Tooltips.showIfPresent(strings, it) }
        if (!open) return null
        var result = items
        if (items.isEmpty()) ImGui.textDisabled(strings.getString("inspector.list.empty"))
        items.forEachIndexed { i, value ->
            ImGui.pushID(i)
            ImGui.textUnformatted("${i + 1}")
            MImGui.sameLineIfFits(ImGui.getFrameHeight())
            if (ImGui.arrowButton("##up", ImGuiDir.Up)) result = StringListEdit.move(items, i, i - 1)
            record("$id.$i.up")
            Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
            MImGui.sameLineIfFits(ImGui.getFrameHeight())
            if (ImGui.arrowButton("##down", ImGuiDir.Down)) result = StringListEdit.move(items, i, i + 1)
            record("$id.$i.down")
            Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
            MImGui.sameLineIfFits(MImGui.buttonWidth("-"))
            if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) result = StringListEdit.remove(items, i)
            record("$id.$i.remove")
            val draft = ImString(value, 256)
            ImGui.setNextItemWidth(-1f)
            if (ImGui.inputText("##value", draft)) result = StringListEdit.set(items, i, draft.get())
            record("$id.$i.value")
            Tooltips.showIfPresent(strings, "inspector.list.item.tooltip")
            picker?.draw("$id.$i", i, value) { picked -> result = StringListEdit.set(items, i, picked) }
            ImGui.popID()
        }
        if (strings.tippedWith(ImGui.button("+##add"), "inspector.list.add.tooltip")) result = StringListEdit.add(items)
        record("$id.add")
        ImGui.treePop()
        return result.takeIf { it != items }
    }
}
