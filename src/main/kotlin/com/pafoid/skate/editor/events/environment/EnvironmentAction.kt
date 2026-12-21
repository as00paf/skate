package com.pafoid.skate.editor.events.environment

import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.events.Event

sealed class EnvironmentAction(eventName: String) : Event(eventName) {
    /** The inspector's weather preset combo: sky colour and fog from [preset], as one undo step. */
    data class ApplyPresetRequested(
        val environment: EnvironmentComponent,
        val preset: EnvironmentPreset,
    ) : EnvironmentAction("environment.action.apply_preset_requested")
}
