package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/** Smallest and largest wheel radius the inspector allows, in metres. */
const val WHEEL_RADIUS_MIN = 0.05
const val WHEEL_RADIUS_MAX = 3.0

/**
 * Largest grip of a [WheelConfig] friction curve. The solvers only cap the tyre's force with it, so any grip up to here
 * is stable; past about 1000 a wheel does not slide even on ice.
 */
const val WHEEL_GRIP_MAX = 1_000_000.0

/**
 * [offset] is the suspension mount in chassis space (+Y up, +Z forward, +X the chassis's left), unscaled by the
 * Transform. Fields follow Jolt's `WheelSettingsWV`.
 */
@Serializable
data class WheelConfig(
    @Contextual val offset: Vector3f = Vector3f(),
    @field:Range(min = WHEEL_RADIUS_MIN, max = WHEEL_RADIUS_MAX, step = 0.01)
    var radius: Float = 0.35f,
    /** Turns with the steering input, up to `VehicleComponent.maxSteerAngle`. */
    var steerable: Boolean = false,
    /** Used only when `VehicleComponent.differentials` is empty: driven wheels are then paired by their order. */
    var driven: Boolean = false,
    /** Width in metres (visuals and debug drawing). */
    @field:Range(min = 0.01, max = 3.0, step = 0.01)
    var width: Float = 0.2f,
    /** Moment of inertia of the wheel, in kg·m² (0.5 × mass × radius² for a solid wheel). */
    @field:Range(min = 0.01, max = 100.0, step = 0.01)
    var inertia: Float = 0.9f,
    /** Angular damping of the wheel (dω/dt = -c·ω), per second. */
    @field:Range(min = 0.0, max = 10.0, step = 0.01)
    var angularDamping: Float = 0.2f,
    /** Brake torque at full brake, in N·m. */
    @field:Range(min = 0.0, max = 100000.0, step = 10.0)
    var maxBrakeTorque: Float = 1500f,
    /** Hand brake torque at full hand brake, in N·m (usually 0 on the front wheels). */
    @field:Range(min = 0.0, max = 100000.0, step = 10.0)
    var maxHandBrakeTorque: Float = 4000f,
    /** Suspension length when fully compressed, in metres. */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var suspensionMinLength: Float = 0.3f,
    /** Suspension length when fully extended (and the spring's rest length), in metres. */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var suspensionMaxLength: Float = 0.5f,
    /** Natural frequency of the suspension spring, in Hz (independent of the vehicle's mass). */
    @field:Range(min = 0.01, max = 20.0, step = 0.01)
    var suspensionFrequency: Float = 1.5f,
    /** Damping ratio of the suspension (0 bounces forever, 1 is critically damped). */
    @field:Range(min = 0.0, max = 5.0, step = 0.01)
    var suspensionDampingRatio: Float = 0.5f,
    /** Grip coefficient against longitudinal slip ratio (|wheel speed − ground speed| / ground speed). */
    val longitudinalFriction: MutableList<CurvePoint> = defaultLongitudinalFriction(),
    /** Grip coefficient against slip angle, in degrees. */
    val lateralFriction: MutableList<CurvePoint> = defaultLateralFriction(),
    /**
     * A sled runner or ski instead of a tyre: it never spins, is never driven or braked and has no rolling resistance.
     * It slides with the ground's Coulomb friction along its length (snow 0.12, ice 0.03) and grips sideways with
     * [lateralFriction] times the ground's friction, so it has little lateral grip: raise the curve for edged skis.
     * Jolt vehicles with a runner run on `RaycastVehicleSolver` instead of Jolt's native vehicle.
     */
    var runner: Boolean = false,
) {
    fun deepCopy() = copy(
        offset = Vector3f(offset),
        longitudinalFriction = LinearCurves.copyOf(longitudinalFriction),
        lateralFriction = LinearCurves.copyOf(lateralFriction),
    )
}

/** What a wheel did during the last fixed step; read-only, for visuals, audio and HUDs. */
class WheelState {
    var grounded = false

    /** World-space point where the wheel touches the ground; zero while not [grounded]. */
    val contactPoint = Vector3f()

    /** World-space unit normal of the ground at [contactPoint]; zero while not [grounded]. */
    val contactNormal = Vector3f()

    /**
     * Surface id (`SurfaceType`) under the wheel: a body's mesh material surface, or terrain's splat, snow or water
     * surface at [contactPoint]; null while not [grounded], or when no surface lookup is set (outside `PhysicsSystem`).
     */
    var contactSurface: String? = null

    /** Most sideways force the tyre can take on the ground it touches, as a share of [load]; 0 while not [grounded]. */
    var sideGrip = 0f

    /** How far the suspension is compressed from full extension, in metres. */
    var compression = 0f

    /** Current steering angle in radians; positive steers right (toward the chassis's -X side). */
    var steerAngle = 0f

    /** Force pressing the wheel on the ground, in newtons. */
    var load = 0f

    /** Spin speed in rad/s, positive when rolling forward. */
    var angularVelocity = 0f

    /** Spin angle in radians, in [0, 2π). */
    var rotationAngle = 0f

    /** |wheel surface speed − ground speed| / ground speed, at the end of the step. */
    var longitudinalSlip = 0f

    /** Angle between the wheel's heading and its ground velocity, in radians. */
    var lateralSlip = 0f
}

/**
 * Jolt's wheeled-vehicle model: Jolt simulates it natively, Bullet and Simple (and Jolt vehicles with a
 * [WheelConfig.runner]) through `RaycastVehicleSolver`. Game code sets [throttle], [steering], [brake] and [handBrake]
 * every frame.
 *
 * Ground friction: on Bullet and Simple, wheels on terrain take the friction and rolling resistance of the surface
 * under them (the splat layer, snow cover, water: `SurfaceTypes`), as bodies do; on a body they take its friction.
 * Jolt's native vehicle takes the terrain body's fixed friction (0.6) and no rolling resistance. With
 * [VehicleComponent.surfaceGrip] every ground follows its surface, the same on all backends.
 */
@Serializable
data class VehicleComponent(
    val wheels: MutableList<WheelConfig> = mutableListOf(
        WheelConfig(Vector3f(-0.8f, -0.3f, 1.2f), steerable = true, maxHandBrakeTorque = 0f),
        WheelConfig(Vector3f(0.8f, -0.3f, 1.2f), steerable = true, maxHandBrakeTorque = 0f),
        WheelConfig(Vector3f(-0.8f, -0.3f, -1.2f), driven = true),
        WheelConfig(Vector3f(0.8f, -0.3f, -1.2f), driven = true),
    ),
    val engine: VehicleEngine = VehicleEngine(),
    val transmission: VehicleTransmission = VehicleTransmission(),
    /** Differentials, each driving one axle; empty: one per pair of driven wheels (see [effectiveDifferentials]). */
    val differentials: MutableList<VehicleDifferential> = mutableListOf(),
    /** Faster / slower differential speed ratio at which all torque goes to the slower differential (above 1). */
    @field:Range(min = 1.01, max = 1000.0, step = 0.01)
    var differentialLimitedSlipRatio: Float = 1.4f,
    /** Anti-roll bars, front then rear for the default car. */
    val antiRollBars: MutableList<VehicleAntiRollBar> = mutableListOf(VehicleAntiRollBar(0, 1), VehicleAntiRollBar(2, 3)),
    /** Largest angle the steering wheels turn to at full steering, in radians. */
    @field:Range(min = 0.0, max = 1.5, step = 0.01)
    var maxSteerAngle: Float = 0.5f,
    /** Largest pitch or roll the vehicle may reach before it is held up, in radians; π (the default) is off. */
    @field:Range(min = 0.0, max = 3.1416, step = 0.01)
    var maxPitchRollAngle: Float = PI_F,
    /** Air drag in newtons per (m/s)² of speed; 0 (the default) is none, a road car has about 0.4. */
    @field:Range(min = 0.0, max = 20.0, step = 0.01)
    var airDrag: Float = 0f,
    /** Force pressing the chassis onto its wheels, in newtons per (m/s)² of forward speed; 0 (the default) is none. */
    @field:Range(min = 0.0, max = 50.0, step = 0.01)
    var downforce: Float = 0f,
    /**
     * Tyres grip by the surface under them, a mesh's material surface included: the body's friction (terrain: 0.6)
     * gives the grip on concrete, the surface's `skateGrip` scales it, and its rolling resistance slows the vehicle.
     * Runners slide on the surface's friction. Off (the default): only the ground friction described above.
     */
    var surfaceGrip: Boolean = false,
) : Component() {
    /** -1 (full reverse) to 1 (full forward); in [TransmissionMode.AUTO] a negative value selects reverse. */
    @Transient
    var throttle = 0f

    /** -1 (left) to 1 (right). */
    @Transient
    var steering = 0f

    /** 0 to 1. */
    @Transient
    var brake = 0f

    /** 0 to 1. */
    @Transient
    var handBrake = 0f

    /** [TransmissionMode.MANUAL]: set to shift one gear up; cleared when the shift is made. */
    @Transient
    var shiftUp = false

    /** [TransmissionMode.MANUAL]: set to shift one gear down (into neutral, then reverse); cleared when made. */
    @Transient
    var shiftDown = false

    /** The inputs after the driver assists (`VehicleAssists`); null without them. */
    @Transient
    internal var assisted: VehicleControls? = null

    /** What the solvers read: [assisted], or the inputs as they are. */
    internal val controls: VehicleControls get() = assisted ?: VehicleControls().set(this)

    @Transient
    var wheelStates: List<WheelState> = emptyList()
        internal set

    /** Engine speed after the last fixed step, in RPM. */
    @Transient
    var engineRpm = 0f
        internal set

    /** Gear after the last fixed step: negative for reverse gears, 0 neutral, 1 first gear. */
    @Transient
    var currentGear = 0
        internal set

    internal fun ensureWheelStates(): List<WheelState> {
        if (wheelStates.size != wheels.size) wheelStates = wheels.map { WheelState() }
        return wheelStates
    }

    /**
     * [differentials] when set, else one per pair of driven wheels in wheel order, sharing the engine torque evenly.
     */
    fun effectiveDifferentials(): List<VehicleDifferential> {
        if (differentials.isNotEmpty()) return differentials
        val driven = wheels.indices.filter { wheels[it].driven }
        val pairs = driven.chunked(2)
        return pairs.map { pair -> VehicleDifferential(pair[0], pair.getOrElse(1) { -1 }, engineTorqueRatio = 1f / pairs.size) }
    }

    /** True when a wheel is a [WheelConfig.runner]: Jolt's native vehicle has no runners. */
    fun hasRunners(): Boolean = wheels.any { it.runner }

    /** A copy of the saved settings sharing no mutable state (native vehicles compare it to rebuild after edits). */
    fun settingsSnapshot(): VehicleComponent = VehicleComponent(
        wheels = wheels.mapTo(ArrayList()) { it.deepCopy() },
        engine = engine.copy(torqueCurve = LinearCurves.copyOf(engine.torqueCurve)),
        transmission = transmission.copy(
            gearRatios = ArrayList(transmission.gearRatios),
            reverseGearRatios = ArrayList(transmission.reverseGearRatios),
        ),
        differentials = differentials.mapTo(ArrayList()) { it.copy() },
        differentialLimitedSlipRatio = differentialLimitedSlipRatio,
        antiRollBars = antiRollBars.mapTo(ArrayList()) { it.copy() },
        maxSteerAngle = maxSteerAngle,
        maxPitchRollAngle = maxPitchRollAngle,
        airDrag = airDrag,
        downforce = downforce,
        surfaceGrip = surfaceGrip,
    )
}

private const val PI_F = 3.1415927f
