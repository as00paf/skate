package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/**
 * Makes its object the visual of one wheel of the [VehicleComponent] on its parent (PHY-61). In Play, the physics
 * system sets the object's local Transform each frame from that wheel's [WheelConfig] and [WheelState]: at the wheel's
 * mount, down its suspension, turned by its steer angle and spun about its axle. Put it on a direct child of the
 * vehicle object (the wheel mesh or an empty parent of it). The Transform is not changed in the editor.
 *
 * The vehicle object should not be scaled unevenly: the position takes the parent's scale into account, but a spinning
 * child of an unevenly scaled parent is drawn skewed. Keep the chassis mesh on another child instead.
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
    /**
     * Rotation of the object at rest, in Euler degrees, applied before steering and spin: turns a mesh modelled along
     * another axis (a cylinder standing on Y, for example 0, 0, 90) so its axle lies on X.
     */
    @Contextual val restRotation: Vector3f = Vector3f(),
) : Component()
