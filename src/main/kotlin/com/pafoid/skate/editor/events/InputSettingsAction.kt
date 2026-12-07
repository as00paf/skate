package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.RumbleProfile

sealed class InputSettingsAction(eventName: String) : Event(eventName) {
    /** [before] and [after] are snapshots; the handler applies [after] to the project's live settings. */
    data class SetDeadZones(val before: DeadZoneSettings, val after: DeadZoneSettings, val label: String) :
        InputSettingsAction("input_settings.set_dead_zones")

    /** INP-17: the project's rumble profiles go from [before] to [after]; [labelKey] names the edit (save or delete). */
    data class SetRumbleProfiles(val before: List<RumbleProfile>, val after: List<RumbleProfile>, val labelKey: String) :
        InputSettingsAction("input_settings.set_rumble_profiles")
}
