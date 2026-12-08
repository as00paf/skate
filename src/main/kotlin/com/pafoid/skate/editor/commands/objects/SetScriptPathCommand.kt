package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.ScriptComponent

/** EDT-123: points a [ScriptComponent] at another script file, as one undoable step (the inspector's Script field). */
class SetScriptPathCommand(private val component: ScriptComponent, path: String) : Command {
    private val before = component.path
    private val after = path.trim()

    val isNoOp: Boolean get() = before == after

    override fun execute() {
        component.path = after
    }

    override fun undo() {
        component.path = before
    }

    override fun getDisplayName(): String = "Set Script"
    override fun getTargetName(): String? = component.gameObject?.name
}
