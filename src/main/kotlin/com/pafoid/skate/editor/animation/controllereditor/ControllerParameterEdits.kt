package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.ecs.components.Animator

/** Parameter edits of the Animator window, including declaring the parameters the preview character writes (ANI-26). */
class ControllerParameterEdits(
    private val controller: AnimatorWindowController,
    /** Parameters the character owning an Animator writes every frame (GPL-31). */
    private val writtenParameters: (Animator?) -> List<ParameterDef>,
) {

    fun add(type: ParameterType): String? {
        val base = when (type) { ParameterType.FLOAT -> "newFloat"; ParameterType.BOOL -> "newBool"; ParameterType.TRIGGER -> "newTrigger" }
        val taken = controller.parameters().map { it.name }.toSet()
        var name = base
        var n = 2
        while (name in taken) name = base + n++
        return if (controller.editWhole(ControllerAction.ADD_PARAMETER) { it.addParameter(ParameterDef(name, type)) }) name else null
    }

    fun rename(old: String, new: String): Boolean {
        val trimmed = new.trim()
        if (trimmed == old) return false
        return controller.editWhole(ControllerAction.RENAME_PARAMETER) { it.renameParameter(old, trimmed) }
    }

    /** Changes type or default; conditions whose operator no longer fits are flagged by warnings, not deleted. */
    fun set(name: String, type: ParameterType, default: Float) =
        controller.editWhole(ControllerAction.SET_PARAMETER) { it.updateParameter(name) { p -> p.copy(type = type, default = default) } }

    fun remove(name: String) = controller.editWhole(ControllerAction.REMOVE_PARAMETER) { it.removeParameter(name) }

    /**
     * Parameters the preview character writes every frame (speed, air time...) that the controller does not declare
     * yet, with the type and default the character publishes. Empty without a preview or a character behind it.
     */
    fun characterParameters(): List<ParameterDef> {
        val a = controller.fullAsset ?: return emptyList()
        val declared = a.parameters.map { it.name }.toSet()
        return writtenParameters(controller.preview).filter { it.name !in declared }.distinctBy { it.name }
    }

    /** Declares the written parameter [name] as the character publishes it (one undo step). */
    fun declareCharacterParameter(name: String): Boolean {
        val p = characterParameters().firstOrNull { it.name == name } ?: return false
        return controller.editWhole(ControllerAction.ADD_PARAMETER) { it.addParameter(p) }
    }

    /** Declares every written parameter not declared yet, in one undo step. */
    fun declareAllCharacterParameters(): Boolean {
        val missing = characterParameters()
        if (missing.isEmpty()) return false
        return controller.editWhole(ControllerAction.ADD_PARAMETER) { e -> missing.forEach(e::addParameter) }
    }
}
