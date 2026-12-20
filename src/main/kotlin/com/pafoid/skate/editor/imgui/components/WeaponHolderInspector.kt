package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import imgui.ImGui

private const val HOLDER = "component.WeaponHolderComponent"

/**
 * WeaponHolderComponent inspector: [WeaponHolderComponent.weapons] as an ordered list with a picker over the weapons
 * the game defines (a missing id is flagged), saved as one undoable field change; the other fields stay generic.
 */
fun WeaponHolderComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val defined = engine.weapons.all.map { it.id }
    val picker = StringListEditor.ItemPicker { id, _, value, onPick ->
        ImGui.setNextItemWidth(-1f)
        if (ImGui.beginCombo("##weapon.$id", strings.getString("$HOLDER.weapons.pick"))) {
            defined.forEach { name -> if (ImGui.selectable("$name##$id.$name", name == value)) onPick(name) }
            ImGui.endCombo()
        }
        if (value.isNotEmpty() && value !in defined) {
            ImGui.textColored(1f, 0.6f, 0.2f, 1f, strings.getString("$HOLDER.weapons.missing", value))
        }
    }
    val label = strings.getString("$HOLDER.weapons")
    StringListEditor.draw(engine, "weaponHolder.weapons", label, "$HOLDER.weapons.tooltip", weapons.toList(), picker)
        ?.let { edited ->
            val field = WeaponHolderComponent::class.java.getDeclaredField("weapons")
            engine.eventSystem.publish(ComponentFieldAction.Set(this, field, edited.toMutableList()))
        }
    reflectedImgui(engine, skip = setOf("weapons"))
}
