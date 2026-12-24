package com.pafoid.skate.engine.ecs.components

/** What a vehicle's pedals and steering are set to, in the ranges of [VehicleComponent]'s inputs. */
class VehicleControls {
    var throttle = 0f
    var steering = 0f
    var brake = 0f
    var handBrake = 0f

    /** Share of [brake] each wheel gets, in wheel order; a wheel past its end gets all of it. */
    var brakeShares = FloatArray(0)

    /** Share of their sideways grip the wheels that do not steer keep; under 1 the back of the vehicle slides out. */
    var rearGrip = 1f

    /** Takes [vehicle]'s inputs, clamped to their ranges. */
    fun set(vehicle: VehicleComponent): VehicleControls {
        throttle = vehicle.throttle.coerceIn(-1f, 1f)
        steering = vehicle.steering.coerceIn(-1f, 1f)
        brake = vehicle.brake.coerceIn(0f, 1f)
        handBrake = vehicle.handBrake.coerceIn(0f, 1f)
        brakeShares.fill(1f)
        rearGrip = 1f
        return this
    }

    fun brakeShare(wheel: Int): Float = brakeShares.getOrElse(wheel) { 1f }

    /** Torque of the brake and the hand brake on [wheel], in N·m. */
    fun brakeTorque(wheel: Int, config: WheelConfig): Float =
        brake * brakeShare(wheel) * config.maxBrakeTorque + handBrake * config.maxHandBrakeTorque
}
