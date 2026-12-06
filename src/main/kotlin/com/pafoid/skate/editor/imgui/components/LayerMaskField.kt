package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.CollisionLayers
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import imgui.ImGui

/**
 * Inspector widget for a [LayerMask] field (PHY-36): a combo with one checkbox per layer, named from the project's
 * collision layers (PHY-30). It lists layer 0, the named layers and any other layer set in the mask.
 */
object LayerMaskField {

    /** The project's name for [layer], else "Default" for layer 0 and "Layer N" for the others. */
    fun layerName(strings: StringManager, layer: Int, table: CollisionLayerTable = Physics3DFactory.collisionLayers): String =
        table.nameOf(layer) ?: if (layer == 0) strings.getString("physics.layer.default") else strings.getString("physics.layer.name", layer)

    fun summary(strings: StringManager, mask: Int, table: CollisionLayerTable = Physics3DFactory.collisionLayers): String = CollisionLayers.summary(
        mask,
        name = { layerName(strings, it, table) },
        everything = strings.getString("physics.layer.everything"),
        nothing = strings.getString("physics.layer.nothing"),
        many = { strings.getString("physics.layer.many", it) },
    )

    /** Draws the row and returns the possibly edited mask. */
    fun draw(strings: StringManager, label: String, id: String, mask: Int): Int {
        val table = Physics3DFactory.collisionLayers
        var result = mask
        MImGui.row(label, id) {
            if (ImGui.beginCombo("##layers", summary(strings, mask, table))) {
                if (strings.tipped(ImGui.smallButton(strings.getString("physics.layer.everything")), "physics.layer.everything")) result = ALL_LAYERS
                ImGui.sameLine()
                if (strings.tipped(ImGui.smallButton(strings.getString("physics.layer.nothing")), "physics.layer.nothing")) result = CollisionLayers.NONE
                ImGui.separator()
                for (layer in table.pickerLayers(result)) {
                    val on = CollisionLayers.contains(result, layer)
                    if (ImGui.checkbox(layerName(strings, layer, table) + "##layer$layer", on)) result = CollisionLayers.with(result, layer, !on)
                }
                ImGui.separator()
                MImGui.textDisabled(strings.getString("physics.layer.hint"))
                ImGui.endCombo()
            }
        }
        return result
    }
}
