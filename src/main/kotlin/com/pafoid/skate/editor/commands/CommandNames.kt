package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.core.StringManager

object CommandNames {
    fun key(command: Command): String = "command.${command.javaClass.simpleName}"

    fun displayName(command: Command, strings: StringManager): String {
        (command as? KeyedCommand)?.let { keyed ->
            if (strings.hasString(keyed.displayNameKey)) {
                val args = keyed.displayNameArgs
                return if (args.isEmpty()) strings.getString(keyed.displayNameKey) else strings.getString(keyed.displayNameKey, *args.toTypedArray())
            }
        }
        val key = key(command)
        return if (strings.hasString(key)) strings.getString(key) else command.getDisplayName()
    }

    fun targetName(command: Command, strings: StringManager): String? =
        command.getTargetName()?.let { if (strings.hasString(it)) strings.getString(it) else it }
}
