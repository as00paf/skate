package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** One point of a piecewise-linear curve (PHY-19c): input [x], value [y]. */
@Serializable
data class CurvePoint(var x: Float = 0f, var y: Float = 0f)

/**
 * Piecewise-linear curves given as [CurvePoint] lists, with the rules of Jolt's `LinearCurve` so both vehicle
 * backends read a curve the same way: points sorted by x, the end values held beyond the ends, 0 for no points.
 */
object LinearCurves {
    fun value(points: List<CurvePoint>, x: Float): Float {
        if (points.isEmpty()) return 0f
        // First point whose x is not below the input (std::lower_bound)
        var i = 0
        while (i < points.size && points[i].x < x) i++
        if (i == 0) return points[0].y
        if (i == points.size) return points[points.size - 1].y
        val a = points[i - 1]
        val b = points[i]
        return a.y + (x - a.x) * (b.y - a.y) / (b.x - a.x)
    }

    fun copyOf(points: List<CurvePoint>): MutableList<CurvePoint> = points.mapTo(ArrayList()) { it.copy() }
}

/** How a [VehicleTransmission] changes gear. */
enum class TransmissionMode {
    /** Shifts by itself at [VehicleTransmission.shiftUpRpm] and [VehicleTransmission.shiftDownRpm]; a negative throttle selects reverse. */
    AUTO,

    /** Stays in its gear; game code shifts with `VehicleComponent.shiftUp` / `shiftDown` (it starts in neutral). */
    MANUAL,
}

/** The engine of a [VehicleComponent] (PHY-19c), as in Jolt's `VehicleEngineSettings`. */
@Serializable
data class VehicleEngine(
    /** Torque at full throttle at the peak of [torqueCurve], in N·m. */
    @field:Range(min = 0.0, max = 100000.0, step = 10.0)
    var maxTorque: Float = 500f,
    /** Idle speed: the engine never turns slower, in revolutions per minute. */
    @field:Range(min = 0.0, max = 20000.0, step = 50.0)
    var minRpm: Float = 1000f,
    /** Red line: the engine never turns faster, in revolutions per minute. */
    @field:Range(min = 1.0, max = 30000.0, step = 50.0)
    var maxRpm: Float = 6000f,
    /** Torque factor (0 to 1) against RPM / [maxRpm]. */
    val torqueCurve: MutableList<CurvePoint> = mutableListOf(CurvePoint(0f, 0.8f), CurvePoint(0.66f, 1f), CurvePoint(1f, 0.8f)),
    /** Moment of inertia of the engine, in kg·m². */
    @field:Range(min = 0.01, max = 100.0, step = 0.01)
    var inertia: Float = 0.5f,
    /** Angular damping of the engine (dω/dt = -c·ω), per second. */
    @field:Range(min = 0.0, max = 10.0, step = 0.01)
    var angularDamping: Float = 0.2f,
)

/** The gearbox and clutch of a [VehicleComponent] (PHY-19c), as in Jolt's `VehicleTransmissionSettings`. */
@Serializable
data class VehicleTransmission(
    var mode: TransmissionMode = TransmissionMode.AUTO,
    /** Forward gear ratios (engine turns per gearbox output turn), first gear first; all positive. */
    val gearRatios: MutableList<Float> = mutableListOf(2.66f, 1.78f, 1.3f, 1f, 0.74f),
    /** Reverse gear ratios; all negative. */
    val reverseGearRatios: MutableList<Float> = mutableListOf(-2.9f),
    /** Time the engine is disconnected while an automatic shift happens, in seconds. */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var switchTime: Float = 0.5f,
    /** Time the clutch takes to engage fully after an automatic shift, in seconds. */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var clutchReleaseTime: Float = 0.3f,
    /** Wait after the clutch engages before another automatic shift, in seconds. */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var switchLatency: Float = 0.5f,
    /** Automatic mode shifts up above this engine speed, in RPM. */
    @field:Range(min = 1.0, max = 30000.0, step = 50.0)
    var shiftUpRpm: Float = 4000f,
    /** Automatic mode shifts down below this engine speed, in RPM. */
    @field:Range(min = 1.0, max = 30000.0, step = 50.0)
    var shiftDownRpm: Float = 2000f,
    /** Clutch strength when fully engaged: torque = strength × (engine speed − wheel speed at the clutch), in kg·m²/s. */
    @field:Range(min = 0.01, max = 1000.0, step = 0.1)
    var clutchStrength: Float = 10f,
)

/**
 * A differential: carries engine torque to one axle (PHY-19c), as in Jolt's `VehicleDifferentialSettings`. Wheel
 * indices point into `VehicleComponent.wheels`; -1 means no wheel on that side.
 */
@Serializable
data class VehicleDifferential(
    var leftWheel: Int = -1,
    var rightWheel: Int = -1,
    /** Gearbox output turns per wheel turn. */
    @field:Range(min = 0.01, max = 50.0, step = 0.01)
    var differentialRatio: Float = 3.42f,
    /** Share of the torque sent to the right wheel (0 all left, 0.5 even, 1 all right). */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var leftRightSplit: Float = 0.5f,
    /** Faster / slower wheel speed ratio at which all torque goes to the slower wheel (above 1; large for an open differential). */
    @field:Range(min = 1.01, max = 1000.0, step = 0.01)
    var limitedSlipRatio: Float = 1.4f,
    /** Share of the engine torque this differential gets; the shares of all differentials add up to 1. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01)
    var engineTorqueRatio: Float = 1f,
)

/**
 * An anti-roll bar between two wheels (PHY-19c), as in Jolt's `VehicleAntiRollBar`: when one side compresses more,
 * it pushes that side down and the other up, so the body rolls less in turns.
 */
@Serializable
data class VehicleAntiRollBar(
    var leftWheel: Int = 0,
    var rightWheel: Int = 1,
    /** Spring constant of the bar, in N/m of suspension length difference. */
    @field:Range(min = 0.0, max = 1000000.0, step = 100.0)
    var stiffness: Float = 1000f,
)

/** Default tyre grip against longitudinal slip ratio (Jolt's default curve). */
fun defaultLongitudinalFriction(): MutableList<CurvePoint> =
    mutableListOf(CurvePoint(0f, 0f), CurvePoint(0.06f, 1.2f), CurvePoint(0.2f, 1f))

/** Default tyre grip against slip angle in degrees (Jolt's default curve). */
fun defaultLateralFriction(): MutableList<CurvePoint> =
    mutableListOf(CurvePoint(0f, 0f), CurvePoint(3f, 1.2f), CurvePoint(20f, 1f))
