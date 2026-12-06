package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CollisionLayers
import imgui.ImGui
import com.pafoid.skate.engine.physics3d.LayerMask

/** Inspector widget for a [LayerMask] field: a combo listing one checkbox per layer (PHY-36). */
object LayerMaskField {

    fun layerName(strings: StringManager, layer: Int): String = strings.getString("physics.layer.name", layer)

    fun summary(strings: StringManager, mask: Int): String = CollisionLayers.summary(
        mask,
        name = { layerName(strings, it) },
        everything = strings.getString("physics.layer.everything"),
        nothing = strings.getString("physics.layer.nothing"),
        many = { strings.getString("physics.layer.many", it) },
    )

    /** Draws the row and returns the possibly edited mask. */
    fun draw(strings: StringManager, label: String, id: String, mask: Int): Int {
        var result = mask
        MImGui.row(label, id) {
            if (ImGui.beginCombo("##layers", summary(strings, mask))) {
                if (strings.tipped(ImGui.smallButton(strings.getString("physics.layer.everything")), "physics.layer.everything")) result = ALL_LAYERS
                ImGui.sameLine()
                if (strings.tipped(ImGui.smallButton(strings.getString("physics.layer.nothing")), "physics.layer.nothing")) result = CollisionLayers.NONE
                ImGui.separator()
                for (layer in 0 until CollisionLayers.COUNT) {
                    val on = CollisionLayers.contains(result, layer)
                    if (ImGui.checkbox(layerName(strings, layer) + "##layer$layer", on)) result = CollisionLayers.with(result, layer, !on)
                }
                ImGui.endCombo()
            }
        }
        return result
    }
}
