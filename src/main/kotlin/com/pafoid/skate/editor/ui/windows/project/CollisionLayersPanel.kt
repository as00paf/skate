package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.LayerMaskField
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.CollisionLayers
import imgui.ImGui
import imgui.flag.ImGuiTableFlags
import imgui.flag.ImGuiTableRowFlags
import imgui.type.ImString

/**
 * Project Settings › Collision Layers (PHY-30): layer names and the layer-vs-layer matrix. Every change publishes
 * [ProjectEvent.SetCollisionLayersRequested] with a new table, one undoable command each; a name is committed when its
 * field loses focus.
 */
class CollisionLayersPanel(
    private val strings: StringManager,
    private val eventSystem: EventSystem,
    private val table: () -> CollisionLayerTable?,
) {
    private val nameBuffers = Array(CollisionLayers.COUNT) { ImString("", NAME_CAPACITY) }

    /** Layer whose name field is focused; its buffer is not overwritten from the table while typing. */
    private var editingLayer = NOT_EDITING

    fun render() {
        val current = table() ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.layers.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.layers.names"))
        renderNames(current)
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.layers.matrix"))
        renderMatrix(current)
    }

    private fun publish(next: CollisionLayerTable) = eventSystem.publish(ProjectEvent.SetCollisionLayersRequested(next))

    private fun renderNames(current: CollisionLayerTable) {
        for (layer in current.shownLayers()) {
            val buffer = nameBuffers[layer]
            val shown = current.nameOf(layer) ?: ""
            MImGui.propertyRow(strings.getString("settings.project.layers.layer", layer), strings.getString("settings.project.layers.name.desc")) {
                if (layer != 0) ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - ImGui.getFrameHeight() - ImGui.getStyle().itemSpacingX)
                if (editingLayer != layer && buffer.get() != shown) buffer.set(shown)
                ImGui.inputTextWithHint("##layer_name$layer", LayerMaskField.layerName(strings, layer, CollisionLayerTable()), buffer)
                if (ImGui.isItemActive()) editingLayer = layer else if (editingLayer == layer) editingLayer = NOT_EDITING
                if (ImGui.isItemDeactivatedAfterEdit()) {
                    val name = buffer.get().trim()
                    // Layer 0 keeps its row; any other layer leaves the list once its name is cleared
                    if (name != shown) publish(current.withName(layer, name))
                }
                if (layer != 0) {
                    ImGui.sameLine()
                    if (strings.tippedWith(ImGui.button("x##remove_layer$layer"), "settings.project.layers.remove.tooltip")) {
                        publish(CollisionLayerEdits.remove(current, layer))
                    }
                }
            }
        }
        val free = current.firstUnnamed()
        ImGui.beginDisabled(free == null)
        if (strings.tipped(ImGui.button(strings.getString("settings.project.layers.add")), "settings.project.layers.add") && free != null) {
            publish(current.withName(free, strings.getString("physics.layer.name", free)))
        }
        ImGui.endDisabled()
    }

    private fun renderMatrix(current: CollisionLayerTable) {
        val layers = current.shownLayers()
        val flags = ImGuiTableFlags.Borders or ImGuiTableFlags.SizingFixedFit or ImGuiTableFlags.ScrollX
        if (!ImGui.beginTable("##layer_matrix", layers.size + 1, flags)) return
        ImGui.tableNextRow(ImGuiTableRowFlags.Headers)
        layers.forEachIndexed { column, layer ->
            ImGui.tableSetColumnIndex(column + 1)
            ImGui.text(layer.toString())
            Tooltips.always(LayerMaskField.layerName(strings, layer, current))
        }
        // Lower triangle with the diagonal: the matrix is symmetric, so each pair has one checkbox
        layers.forEachIndexed { row, a ->
            ImGui.tableNextRow()
            ImGui.tableSetColumnIndex(0)
            ImGui.text("$a  ${LayerMaskField.layerName(strings, a, current)}")
            for (column in 0..row) {
                val b = layers[column]
                ImGui.tableSetColumnIndex(column + 1)
                val on = current.collides(a, b)
                if (ImGui.checkbox("##pair_${a}_$b", on)) publish(current.withPair(a, b, !on))
                Tooltips.always(strings.getString("settings.project.layers.pair", LayerMaskField.layerName(strings, a, current), LayerMaskField.layerName(strings, b, current)))
            }
        }
        ImGui.endTable()
    }

}

private const val NAME_CAPACITY = 64
private const val NOT_EDITING = -1

/** Table edits behind the panel's buttons, free of ImGui so they can be tested. */
object CollisionLayerEdits {
    /** Clears [layer]'s name and makes it collide with everything again, so a re-added layer starts clean. */
    fun remove(table: CollisionLayerTable, layer: Int): CollisionLayerTable =
        (0 until CollisionLayers.COUNT).fold(table.withName(layer, "")) { t, other -> t.withPair(layer, other, true) }
}
