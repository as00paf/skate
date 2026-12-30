package com.pafoid.skate.editor.commands.input

import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.StickDeadZone
import com.pafoid.skate.engine.input.TriggerDeadZone

fun DeadZoneSettings.snapshot(): DeadZoneSettings = DeadZoneSettings(
    leftStick.copy(), rightStick.copy(), leftTrigger.copy(), rightTrigger.copy(),
)

fun DeadZoneSettings.copyFrom(from: DeadZoneSettings) {
    fun StickDeadZone.set(o: StickDeadZone) { mode = o.mode; inner = o.inner; outer = o.outer; curve = o.curve; sensitivity = o.sensitivity }
    fun TriggerDeadZone.set(o: TriggerDeadZone) { inner = o.inner; outer = o.outer; curve = o.curve; pressThreshold = o.pressThreshold }
    leftStick.set(from.leftStick)
    rightStick.set(from.rightStick)
    leftTrigger.set(from.leftTrigger)
    rightTrigger.set(from.rightTrigger)
}

fun InputMappings.copyFrom(from: InputMappings) {
    deadZones.copyFrom(from.deadZones)
    bindings = from.bindings
    actionsPath = from.actionsPath
    rumbleProfiles = from.rumbleProfiles
}

class SetDeadZonesCommand(
    target: DeadZoneSettings,
    before: DeadZoneSettings,
    after: DeadZoneSettings,
    private val label: String? = null,
) : SetValueCommand<DeadZoneSettings>(
    before.snapshot(), after.snapshot().also { it.validate() }, { "command.target.input_settings" }, { target.copyFrom(it) },
), KeyedCommand {
    override val displayNameKey: String get() = if (label == null) "command.dead_zones.edit_all" else "command.dead_zones.edit"
    override val displayNameArgs: List<Any> get() = listOfNotNull(label)
    override fun getDisplayName(): String = displayNameKey
}
