package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.settings.AudioSettings

class EditAudioBusesCommand(read: () -> AudioSettings, write: (AudioSettings) -> Unit, settings: AudioSettings) :
    SetValueCommand<AudioSettings>(read(), settings.validate(), { "Mixer" }, write)
