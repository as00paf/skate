package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import imgui.ImGui
import java.util.Locale

private const val INPUT_STATE = "component.InputStateComponent"

/** Pure text of the live rows of the InputStateComponent inspector (INP-14). */
object InputStateReadout {
    fun vector(x: Float, y: Float): String = String.format(Locale.ROOT, "%.2f, %.2f", x, y)

    /** "down" / "pressed" / "released" flags then the value, e.g. `down pressed 1.00`. */
    fun action(a: ActionValue): String {
        val flags = listOfNotNull("down".takeIf { a.down }, "pressed".takeIf { a.pressed }, "released".takeIf { a.released })
        return (flags + String.format(Locale.ROOT, "%.2f", a.value)).joinToString(" ")
    }

    /** Held and edge buttons of the legacy fields, e.g. `sprint jump(pressed)`; [none] when nothing is down. */
    fun buttons(c: InputStateComponent, none: String): String {
        val parts = buildList {
            if (c.sprintPressed) add("sprint")
            if (c.crouchPressed) add("crouch")
            if (c.jumpHeld) add("jump") else if (c.jumpPressed) add("jump(pressed)")
            if (c.mountPressed) add("mount")
            if (c.recallPressed) add("recall")
        }
        return parts.joinToString(" ").ifEmpty { none }
    }
}

/**
 * InputStateComponent inspector (INP-14, EDT-106 Q2): [InputStateComponent.source] through the generic rows (the
 * component is code-only: not offered in Add Component), the two id lists through the List<String> editor (EDT-116;
 * action ids with the action picker), then the live values, read-only, while the scene plays.
 */
fun InputStateComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = setOf("actionBindings", "contexts"))
    ImGui.pushID("inputState.lists")
    StringListEditor.draw(engine, "actionBindings", strings.getString("$INPUT_STATE.actionBindings"), "$INPUT_STATE.actionBindings.tooltip", actionBindings) { id, _, value, onPick ->
        InputActionRefPicker.combo(engine, id, value) { picked -> picked?.let(onPick) }
        InputActionRefPicker.flag(engine, value.ifEmpty { null })
    }?.let { actionBindings = it }
    StringListEditor.draw(engine, "contexts", strings.getString("$INPUT_STATE.contexts"), "$INPUT_STATE.contexts.tooltip", contexts)
        ?.let { contexts = it }
    ImGui.popID()

    sectionHeader(strings.getString("$INPUT_STATE.runtime"))
    Tooltips.showIfPresent(strings, "$INPUT_STATE.runtime${Tooltips.SUFFIX}")
    if (engine.sceneManager.currentScene?.isRunning != true) {
        wrappedHint(strings.getString("$INPUT_STATE.runtime.idle"))
        return
    }
    val none = strings.getString("$INPUT_STATE.live.none")
    liveRow(engine, "moveDirection", InputStateReadout.vector(moveDirection.x, moveDirection.y))
    liveRow(engine, "cameraLook", InputStateReadout.vector(cameraLook.x, cameraLook.y))
    liveRow(engine, "buttons", InputStateReadout.buttons(this, none))
    inspectorRow(strings, "inputState.live.actions", "$INPUT_STATE.live.actions") {
        if (actions.isEmpty()) ImGui.textDisabled(none)
    }
    actions.entries.sortedBy { it.key }.forEach { (id, value) ->
        MImGui.row(id, "inputState.action.$id") { ImGui.textDisabled(InputStateReadout.action(value)) }
    }
}

private fun liveRow(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "inputState.live.$field", "$INPUT_STATE.live.$field") { ImGui.textDisabled(value) }
}
