package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/**
 * The physics system places it each Play frame from its wheel's config and state; the editor leaves it alone. Put it on
 * a direct child of the vehicle, and do not scale the vehicle unevenly: a spinning child of such a parent is drawn
 * skewed.
 */
@Serializable
data class VehicleWheelComponent(
    /** Index of the wheel in the parent's `VehicleComponent.wheels`. */
    @field:Range(min = 0.0, max = 63.0, step = 1.0)
    var wheel: Int = 0,
    /** Turns with the wheel's steer angle. */
    var followSteering: Boolean = true,
    /** Moves up and down with the suspension; off: stays at the suspension's full extension. */
    var followSuspension: Boolean = true,
    /** Spins about the axle (the chassis X axis) as the wheel rolls. */
    var spin: Boolean = true,
    /** Turns a mesh modelled along another axis (a cylinder on Y: 0, 0, 90) so its axle lies on X. */
    @Contextual val restRotation: Vector3f = Vector3f(),
) : Component()
