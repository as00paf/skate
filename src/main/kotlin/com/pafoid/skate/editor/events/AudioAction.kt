package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.AudioComponentSettings
import com.pafoid.skate.editor.commands.objects.ReverbZoneSettings
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.settings.AudioSettings

sealed class AudioAction(eventName: String) : Event(eventName) {
    data class EditReverbZone(val zone: ReverbZone, val settings: ReverbZoneSettings) : AudioAction("audio.edit_reverb_zone")

    data class EditBuses(val settings: AudioSettings) : AudioAction("audio.edit_buses")

    data class EditComponent(val component: AudioComponent, val settings: AudioComponentSettings) : AudioAction("audio.edit_component")
}
