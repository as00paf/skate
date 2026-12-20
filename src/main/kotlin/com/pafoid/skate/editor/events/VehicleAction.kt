package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.physics3d.VehiclePreset

/**
 * The Vehicle inspector's setup row: run as `physics.applyVehiclePreset` and `physics.fitWheels`, one undo step each.
 */
sealed class VehicleAction(eventName: String) : Event(eventName) {
    /** Sets [vehicle] to [preset] on its chassis collider, with the preset's mass on the Rigid Body. */
    data class ApplyPreset(
        val vehicle: VehicleComponent,
        val preset: VehiclePreset,
    ) : VehicleAction("vehicle.applyPreset")

    /** Lays out [vehicle]'s wheels on its chassis collider, keeping every other wheel setting. */
    data class FitWheels(val vehicle: VehicleComponent) : VehicleAction("vehicle.fitWheels")
}
