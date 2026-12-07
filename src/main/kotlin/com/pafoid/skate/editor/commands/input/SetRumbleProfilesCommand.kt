package com.pafoid.skate.editor.commands.input

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.RumbleProfile

/**
 * Replaces the project's rumble profiles (INP-17) with [after]; undo restores [before]. The lists are immutable
 * snapshots. Persistence is handled by the caller (the project is saved after execution).
 */
class SetRumbleProfilesCommand(
    private val target: InputMappings,
    private val before: List<RumbleProfile>,
    private val after: List<RumbleProfile>,
    override val displayNameKey: String,
) : Command, KeyedCommand {
    override fun execute() {
        target.rumbleProfiles = after
    }

    override fun undo() {
        target.rumbleProfiles = before
    }

    override fun getDisplayName(): String = displayNameKey

    /** String key, translated by `CommandNames.targetName`. */
    override fun getTargetName(): String = "command.target.input_settings"
}
