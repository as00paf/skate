package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.CollisionLayers
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import imgui.ImGui

object LayerMaskField {

    fun layerName(strings: StringManager, layer: Int, table: CollisionLayerTable = Physics3DFactory.collisionLayers): String =
        table.nameOf(layer) ?: if (layer == 0) strings.getString("physics.layer.default") else strings.getString("physics.layer.name", layer)

    fun summary(strings: StringManager, mask: Int, table: CollisionLayerTable = Physics3DFactory.collisionLayers): String = CollisionLayers.summary(
        mask,
        name = { layerName(strings, it, table) },
        everything = strings.getString("physics.layer.everything"),
        nothing = strings.getString("physics.layer.nothing"),
        many = { strings.getString("physics.layer.many", it) },
    )

    fun draw(strings: StringManager, label: String, id: String, mask: Int, single: Boolean = false): Int {
        val table = Physics3DFactory.collisionLayers
        var result = mask
        MImGui.row(label, id) {
            if (ImGui.beginCombo("##layers", summary(strings, mask, table))) {
                if (!single) result = allOrNothing(strings, result)
                for (layer in table.pickerLayers(result)) {
                    val on = CollisionLayers.contains(result, layer)
                    val name = layerName(strings, layer, table) + "##layer$layer"
                    if (single) {
                        if (ImGui.radioButton(name, on)) result = 1 shl layer
                    } else if (ImGui.checkbox(name, on)) {
                        result = CollisionLayers.with(result, layer, !on)
                    }
                }
                ImGui.separator()
                MImGui.textDisabled(strings.getString("physics.layer.hint"))
                ImGui.endCombo()
            }
        }
        return result
    }

    private fun allOrNothing(strings: StringManager, mask: Int): Int {
        var result = mask
        val everything = strings.getString("physics.layer.everything")
        if (strings.tipped(ImGui.smallButton(everything), "physics.layer.everything")) result = ALL_LAYERS
        ImGui.sameLine()
        val nothing = strings.getString("physics.layer.nothing")
        if (strings.tipped(ImGui.smallButton(nothing), "physics.layer.nothing")) result = CollisionLayers.NONE
        ImGui.separator()
        return result
    }
}
