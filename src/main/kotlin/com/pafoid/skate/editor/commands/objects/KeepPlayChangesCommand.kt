package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.systems.playchanges.PlayChange

class KeepPlayChangesCommand(private val changes: List<PlayChange>) : Command {
    override val labelKey: String = "command.KeepPlayChangesCommand"
    override val labelArgs: List<Any> get() = listOf(changes.size)

    override fun execute() = changes.forEach { write(it, it.playValue) }

    override fun undo() = changes.asReversed().forEach { write(it, it.editValue) }

    private fun write(change: PlayChange, value: Any?) {
        val component = change.component.get()
        val key = change.key
        if (key == null) {
            ComponentValues.write(component, change.field, value)
        } else {
            @Suppress("UNCHECKED_CAST")
            val map = change.field.get(component) as MutableMap<String, Any?>
            if (value == null) map.remove(key) else map[key] = ComponentValues.copy(value)
        }
        ComponentValues.sceneOf(component)?.isDirty = true
    }

    override fun getTargetName(): String? = changes.map { it.entity }.distinct().singleOrNull()
}
