package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.commands.objects.WaterWaveSettings
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.events.Event

sealed class WaterAction(eventName: String) : Event(eventName) {
    data class EditWaves(
        val water: WaterComponent,
        val before: WaterWaveSettings,
        val after: WaterWaveSettings,
    ) : WaterAction("water.edit_waves")
}
