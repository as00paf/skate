package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.gameplay.vehicle.VehicleRecovery
import com.pafoid.skate.engine.gameplay.vehicle.VehicleTraffic
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

enum class VehicleDriverState {
    NO_PATH,

    HOLDING,

    DRIVING,

    /** Behind a slower vehicle. */
    FOLLOWING,

    PASSING,

    /** Reversing out after it got stuck, or waiting for room to be put back on the path. */
    RECOVERING,

    /** At the end of a path that is no loop. */
    ARRIVED,
}

/**
 * Drives the [VehicleComponent] on the same object along a [DrivingPathComponent]: it sets the inputs a player would,
 * every fixed step. Disabled, it leaves them alone. The vehicle needs an automatic gearbox.
 *
 * It follows or passes the vehicles ahead on the path, the player's too. Stuck, it reverses out; when that fails, or on
 * its side or far off the road, it is put back on the path, as soon as the place is free; while it stays taken, further
 * back.
 */
@Serializable
class VehicleDriverComponent(
    /** The object with the [DrivingPathComponent]; empty: the path nearest to the vehicle when it starts. */
    @GameObjectRef var drivingPath: String = "",
    /** From 0 to 1: how much of the tyres' grip it uses, and how much throttle. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var skill: Float = 0.5f,
    /** Off: brakes and stands still. */
    var driving: Boolean = true,
) : Component() {
    @Transient @Readout
    var state: VehicleDriverState = VehicleDriverState.NO_PATH
        internal set

    /** Times it has crossed the path's first point, going back over it taken off. */
    @Transient @Readout
    var lap: Int = 0
        internal set

    /** Metres along the path from its first point. */
    @Transient @Readout
    var distance: Float = 0f
        internal set

    @Transient @JvmTransient
    internal var followed: DrivingPathComponent? = null

    /** The line [distance] is measured on. */
    @Transient @JvmTransient
    internal var line: DrivingLine? = null

    /** Sideways grip of the tyres on the ground they last touched, in g; 0 before the first contact. */
    @Transient @JvmTransient
    internal var grip = 0f

    @Transient @JvmTransient
    internal val traffic = VehicleTraffic()

    @Transient @JvmTransient
    internal val recovery = VehicleRecovery()

    /** Counts laps from [lap] on, for a race that starts again wherever the vehicle has been moved to. */
    internal fun countFrom(lap: Int) {
        this.lap = lap
        line = null
        recovery.reset()
    }

    override fun reset() {
        state = VehicleDriverState.NO_PATH
        lap = 0
        distance = 0f
        followed = null
        line = null
        grip = 0f
        traffic.reset()
        recovery.reset()
    }
}
