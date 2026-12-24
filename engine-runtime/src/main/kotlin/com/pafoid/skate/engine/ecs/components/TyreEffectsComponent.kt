package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.vehicle.TyreTracks
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * Tyre marks, smoke and dust for the [VehicleComponent] on the same object, only where a tyre slips more than one of
 * the limits below. Every wheel leaves marks; the wheels that do not steer also raise smoke, or dust in the surface's
 * colour (`TyreEffects`). Both are at their fullest at 1.6 times the limit.
 */
@Serializable
data class TyreEffectsComponent(
    /** Slide limit: degrees between where a wheel points and where it goes. */
    @field:Range(min = 1.0, max = 45.0, step = 0.5)
    var slipAngle: Float = 8f,
    /** Braking limit: the share of its rolling speed a wheel lacks, 1 when it is locked. */
    @field:Range(min = 0.05, max = 1.0, step = 0.01)
    var lockSlip: Float = 0.4f,
    /** Wheelspin limit: how much faster than the ground the tyre's surface moves, in m/s. */
    @field:Range(min = 0.5, max = 50.0, step = 0.5)
    var spinSpeed: Float = 9f,
    /** Share of the light the darkest mark takes away; 0 leaves no marks. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var markDarkness: Float = 0.75f,
    /** Multiplies the number of smoke and dust particles; 0 raises none. */
    @field:Range(min = 0.0, max = 3.0, step = 0.05)
    var smoke: Float = 1f,
) : Component() {
    @Transient @JvmTransient
    internal var tracks: TyreTracks? = null
}
