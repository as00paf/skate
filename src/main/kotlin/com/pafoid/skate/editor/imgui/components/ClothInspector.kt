package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.help.HelpTopics
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.ClothOps
import com.pafoid.skate.editor.operations.ClothSources
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.ui.actions.ClothActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.getComponent
import imgui.ImGui

private val SHEET_FIELDS = setOf("width", "height", "simulateInEditor")
private const val WORN = "cloth.worn"
private const val SIMULATE = "component.ClothComponent.simulateInEditor"

fun ClothComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    SetupCard.whatIsThis(strings, "cloth.what")
    SetupCard.docsLink(strings, HelpTopics.CLOTH)
    wrappedHint(strings.getString("cloth.presets.hint"))
    val go = gameObject
    if (go != null && go.getComponent<RenderComponent>() == null) wrappedHint(strings.getString("cloth.material"))
    ClothRows.presets(strings, ClothRows.SHEET_PRESETS) { preset ->
        if (go != null) {
            val target = ClothOps.OnEntity(Ref.live(go))
            EditorViews.run(ClothOps.applyPreset, ClothOps.PresetArgs(target, preset))
        }
    }
    reflectedOnly(engine, SHEET_FIELDS)
    if (simulateInEditor && ComponentValues.sceneOf(this)?.getComponent<EnvironmentComponent>() == null) {
        wrappedHint(strings.getString("cloth.no_environment"))
    }
    clothState(engine, this)
    if (go != null) rebuildButton(strings) { ClothActions.rebuild(engine, go) }
    sectionHeader(strings.getString("component.ClothComponent.profile"))
    ClothRows.profile(engine, profile, garment = false)
    ImGui.popID()
}

private fun clothState(engine: Engine, cloth: ClothComponent) {
    val strings = engine.stringManager
    val topology = engine.systemManager.getSystem<ClothSystem>()?.solverOf(cloth)?.topology ?: return
    val pinned = topology.pinned.count { it }
    wrappedHint(strings.getString("cloth.summary", topology.particleCount, pinned, topology.edges.count))
    wrappedHint(strings.getString(if (cloth.simulating) "cloth.state.simulating" else "cloth.state.rest"))
}

private fun rebuildButton(strings: StringManager, rebuild: () -> Unit) {
    if (strings.tipped(MImGui.fitButton(strings.label("cloth.rebuild")), "cloth.rebuild")) rebuild()
}

internal object WornCloths {
    fun draw(engine: Engine, equipment: EquipmentComponent) {
        val wearer = equipment.gameObject ?: return
        val items = InspectorItems.get(engine)
        val worn = equipment.equipped.filterValues { items[it.itemId]?.equip?.cloth != null }
        if (worn.isEmpty()) return
        val strings = engine.stringManager
        sectionHeader(strings.getString(WORN))
        Tooltips.showIfPresent(strings, WORN + Tooltips.SUFFIX)
        worn.forEach { (slot, stack) ->
            ImGui.pushID("cloth.worn.$slot")
            ImGui.textUnformatted("$slot: ${stack.itemId}")
            garment(engine, wearer, slot)
            rebuildButton(strings) { ClothActions.rebuild(engine, wearer, slot) }
            ImGui.popID()
        }
        SetupCard.docsLink(strings, HelpTopics.CLOTH)
    }

    private fun garment(engine: Engine, wearer: GameObject, slot: String) {
        val strings = engine.stringManager
        val cloth = ClothSources.garmentCloth(wearer, slot)
        if (cloth == null) {
            wrappedWarning(strings.getString("$WORN.missing"))
            return
        }
        inspectorRow(strings, "simulate", SIMULATE) {
            if (ImGui.checkbox("##simulate", cloth.simulateInEditor)) cloth.simulateInEditor = !cloth.simulateInEditor
        }
        clothState(engine, cloth)
    }
}
