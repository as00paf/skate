package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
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

    /** Last drawn combo, rows (by action id) and group headers as (min x, min y, max x, max y), for tests. */
    internal var lastCombo: FloatArray? = null
    internal val lastRows = LinkedHashMap<String, FloatArray>()
    internal val lastHeaders = ArrayList<String>()

    private fun itemRect() = floatArrayOf(ImGui.getItemRectMinX(), ImGui.getItemRectMinY(), ImGui.getItemRectMaxX(), ImGui.getItemRectMaxY())

    private fun inputSystem(engine: Engine): InputSystem? = engine.systemManager.getSystem<InputSystem>()

    private fun actionMap(engine: Engine): ActionMap? = inputSystem(engine)?.actionMap

    private fun translate(engine: Engine): (String) -> String? =
        { key -> engine.stringManager.getString(key).takeUnless { it.startsWith("!!") } }

    /** Draws the combo on the current line; [id] must be unique in the window. */
    fun combo(engine: Engine, id: String, current: String?, onPick: (String?) -> Unit) {
        val strings = engine.stringManager
        ImGui.setNextItemWidth(-1f)
        val open = ImGui.beginCombo("##pick.$id", strings.getString("inspector.action_ref.pick"))
        Tooltips.show(strings, Tooltips.keyFor("inspector.action_ref.pick"))
        lastCombo = itemRect()
        if (!open) return
        lastRows.clear()
        lastHeaders.clear()
        val filter = filters.getOrPut(id) { ImString(64) }
        ImGui.setNextItemWidth(-1f)
        ImGui.inputTextWithHint("##filter.$id", strings.getString("inspector.action_ref.filter"), filter)
        if (ImGui.selectable("${strings.getString("inspector.action_ref.none")}##none.$id", current.isNullOrEmpty())) onPick(null)
        val input = inputSystem(engine)
        val all = input?.actionMap?.let { InputActionRefs.entries(it.definitions(), translate(engine), input.projectActions.current) }.orEmpty()
        if (all.isEmpty()) ImGui.textDisabled(strings.getString("inspector.action_ref.empty"))
        var context: String? = null
        InputActionRefs.filter(all, filter.get()).forEach { entry ->
            if (entry.context != context) {
                context = entry.context
                ImGui.textDisabled(entry.contextLabel)
                lastHeaders += entry.contextLabel
            }
            val selected = entry.id == current
            if (ImGui.selectable("${entry.label}##$id.${entry.id}", selected)) onPick(entry.id)
            lastRows[entry.id] = itemRect()
            Tooltips.always(entry.where)
            if (selected) ImGui.setItemDefaultFocus()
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
