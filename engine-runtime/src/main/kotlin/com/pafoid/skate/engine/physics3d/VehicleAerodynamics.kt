package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.VehicleComponent
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector3fc

/** The air's force on a vehicle, the same for the native and the raycast vehicles; it acts at the centre of mass. */
internal object VehicleAerodynamics {
    /** Below this speed the air does nothing, so a parked vehicle can fall asleep. */
    private const val MIN_SPEED = 0.5f

    /**
     * [VehicleComponent.airDrag] against [velocity] and [VehicleComponent.downforce] along the chassis's down
     * axis, into [out]. The drag is implicit over the step ([dtOverMass] is the step over the vehicle's mass), so
     * no coefficient can turn the vehicle around.
     */
    fun force(
        vehicle: VehicleComponent,
        velocity: Vector3fc,
        rotation: Quaternionfc,
        dtOverMass: Float,
        out: Vector3f,
    ): Vector3f {
        out.zero()
        val speed = velocity.length()
        if (vehicle.airDrag <= 0f && vehicle.downforce <= 0f || speed < MIN_SPEED) return out
        val drag = vehicle.airDrag.coerceAtLeast(0f) * speed
        out.fma(-drag / (1f + drag * dtOverMass), velocity)
        val forward = rotation.transform(Vector3f(0f, 0f, 1f)).dot(velocity)
        val down = rotation.transform(Vector3f(0f, -1f, 0f))
        return out.fma(vehicle.downforce.coerceAtLeast(0f) * forward * forward, down)
    }
}
