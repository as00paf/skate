package com.pafoid.skate.editor.commands.input

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.RumbleProfile

class SetRumbleProfilesCommand(
    target: InputMappings,
    before: List<RumbleProfile>,
    after: List<RumbleProfile>,
    override val displayNameKey: String,
) : SetValueCommand<List<RumbleProfile>>(before, after, { "command.target.input_settings" }, { target.rumbleProfiles = it }), KeyedCommand {
    override fun getDisplayName(): String = displayNameKey
}
