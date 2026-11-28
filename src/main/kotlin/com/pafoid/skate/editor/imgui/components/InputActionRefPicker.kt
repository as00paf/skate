package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ActionMap
import imgui.ImGui
import imgui.type.ImString

/**
 * The picker half of an input action reference (INP-12): a combo listing the [ActionMap]'s actions grouped by context,
 * with a filter box, and an "unknown action" flag. It only reports the chosen id through `onPick`, like [AssetRefPicker].
 */
object InputActionRefPicker {
    private val filters = HashMap<String, ImString>()

    private fun actionMap(engine: Engine): ActionMap? = engine.systemManager.getSystem<InputSystem>()?.actionMap

    private fun translate(engine: Engine): (String) -> String? =
        { key -> engine.stringManager.getString(key).takeUnless { it.startsWith("!!") } }

    /** Draws the combo on the current line; [id] must be unique in the window. */
    fun combo(engine: Engine, id: String, current: String?, onPick: (String?) -> Unit) {
        val strings = engine.stringManager
        ImGui.setNextItemWidth(-1f)
        if (!ImGui.beginCombo("##pick.$id", strings.getString("inspector.action_ref.pick"))) return
        val filter = filters.getOrPut(id) { ImString(64) }
        ImGui.setNextItemWidth(-1f)
        ImGui.inputTextWithHint("##filter.$id", strings.getString("inspector.action_ref.filter"), filter)
        if (ImGui.selectable("${strings.getString("inspector.action_ref.none")}##none.$id", current.isNullOrEmpty())) onPick(null)
        val all = actionMap(engine)?.let { InputActionRefs.entries(it.definitions(), translate(engine)) }.orEmpty()
        if (all.isEmpty()) ImGui.textDisabled(strings.getString("inspector.action_ref.empty"))
        var context: String? = null
        InputActionRefs.filter(all, filter.get()).forEach { entry ->
            if (entry.context != context) {
                context = entry.context
                ImGui.textDisabled(entry.context)
            }
            if (ImGui.selectable("${entry.label}##$id.${entry.id}", entry.id == current)) onPick(entry.id)
        }
        ImGui.endCombo()
    }

    /** The orange flag under a field whose [current] id is not a known action. */
    fun flag(engine: Engine, current: String?) {
        val map = actionMap(engine) ?: return
        if (!InputActionRefs.isUnknown(current, map.names)) return
        ImGui.pushTextWrapPos(0f)
        ImGui.textColored(1f, 0.6f, 0.2f, 1f, engine.stringManager.getString("inspector.action_ref.unknown", current.orEmpty()))
        ImGui.popTextWrapPos()
    }
}
