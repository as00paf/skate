package com.pafoid.skate.editor.commands

import com.pafoid.skate.engine.core.StringManager

object CommandNames {
    private val wordStart = Regex("(?<=[a-z])(?=[A-Z])")

    fun displayName(command: Command, strings: StringManager): String {
        val args = command.labelArgs
        return if (args.isEmpty()) strings.getString(command.labelKey) else strings.format(command.labelKey, args)
    }

    fun targetName(command: Command, strings: StringManager): String? =
        command.getTargetName()?.let { if (strings.hasString(it)) strings.getString(it) else it }

    fun logName(command: Command): String =
        command.javaClass.simpleName.removeSuffix("Command").replace(wordStart, " ")
}
