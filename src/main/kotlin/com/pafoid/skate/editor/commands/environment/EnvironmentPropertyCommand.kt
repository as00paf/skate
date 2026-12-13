package com.pafoid.skate.editor.commands.environment

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.CommandNames
import com.pafoid.skate.editor.commands.KeyedCommand

class EnvironmentPropertyCommand<T>(
    override val displayNameKey: String,
    private val targetName: String? = null,
    private val setter: (T) -> Unit,
    private val oldValue: T,
    private val newValue: T
) : Command, KeyedCommand {
    override fun execute() {
        setter(newValue)
    }

    override fun undo() {
        setter(oldValue)
    }

    override fun getDisplayName(): String = displayNameKey
    override fun getTargetName(): String? = targetName
}
