package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.components.WHEEL_RADIUS_MAX
import com.pafoid.skate.engine.ecs.components.WHEEL_RADIUS_MIN
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.defaultLateralFriction
import com.pafoid.skate.engine.ecs.components.defaultLongitudinalFriction
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.min

/** A ready-made vehicle setup: the editor's preset row and the CLI read the same [VehiclePresets] data. */
enum class VehiclePreset(val displayName: String) {
    CAR("Car"),
    KART("Kart"),
    SLED("Sled on runners"),
}

/**
 * Everything a [VehiclePreset] sets. Wheels are laid out in axles of two (the -X wheel first, then +X, front axle
 * first) over [wheelbaseFraction] of the chassis length, at the chassis bottom, inset by one wheel width from its
 * sides. Units follow [WheelConfig] and [VehicleComponent].
 */
data class VehiclePresetSpec(
    val preset: VehiclePreset,
    /** Suggested chassis mass in kg (`RigidBody3D.mass`): the engine and brakes are tuned for it. */
    val mass: Float,
    /** Chassis half extents to use when the vehicle has no collider yet, in metres. */
    val chassisHalfExtents: Vector3f,
    val wheelCount: Int,
    /** Distance between the front and rear axles over the chassis length. */
    val wheelbaseFraction: Float,
    val wheelRadius: Float,
    val wheelWidth: Float,
    val wheelInertia: Float,
    val runner: Boolean,
    val frontSteers: Boolean,
    val frontDriven: Boolean,
    val rearDriven: Boolean,
    val maxBrakeTorque: Float,
    /** Foot brake torque on the rear axle: braking takes load off it, so less locks its wheels. */
    val maxRearBrakeTorque: Float,
    /** Hand brake torque on the rear axle (the front gets none). */
    val maxHandBrakeTorque: Float,
    val suspensionMinLength: Float,
    val suspensionMaxLength: Float,
    val suspensionFrequency: Float,
    val suspensionDampingRatio: Float,
    val longitudinalFriction: List<CurvePoint>,
    val lateralFriction: List<CurvePoint>,
    val maxSteerAngle: Float,
    val engine: VehicleEngine,
    val transmission: VehicleTransmission,
    val differentialRatio: Float,
    /** Stiffness of one anti-roll bar per axle; 0 adds none. */
    val antiRollStiffness: Float,
    /** Height of the centre of mass over the chassis bottom, in metres; below 0 it hangs under the chassis. */
    val centerOfMassHeight: Float,
    val airDrag: Float,
    val downforce: Float,
)

/**
 * The vehicle presets as engine data, so the editor and the CLI build the same vehicles. [create] builds a
 * [VehicleComponent] for a chassis; [fitWheels] lays out the wheels a vehicle already has from its chassis bounds.
 */
object VehiclePresets {

    /**
     * A 1500 kg rear-wheel-drive road car: the default [VehicleComponent] with tyres that grip from zero slip and less
     * brake at the rear, so traction control and anti-lock brakes work on it.
     */
    private val CAR = VehiclePresetSpec(
        preset = VehiclePreset.CAR,
        mass = 1500f,
        chassisHalfExtents = Vector3f(1f, 0.3f, 1.8f),
        wheelCount = 4,
        wheelbaseFraction = 0.65f,
        wheelRadius = 0.35f,
        wheelWidth = 0.2f,
        wheelInertia = 1.4f,
        runner = false,
        frontSteers = true,
        frontDriven = false,
        rearDriven = true,
        maxBrakeTorque = 2500f,
        maxRearBrakeTorque = 1200f,
        maxHandBrakeTorque = 4000f,
        suspensionMinLength = 0.3f,
        suspensionMaxLength = 0.5f,
        suspensionFrequency = 1.5f,
        suspensionDampingRatio = 0.5f,
        longitudinalFriction = mutableListOf(CurvePoint(0f, 1.1f), CurvePoint(0.06f, 1.2f), CurvePoint(0.2f, 1f)),
        lateralFriction = defaultLateralFriction(),
        maxSteerAngle = 0.5f,
        engine = VehicleEngine(),
        transmission = VehicleTransmission(),
        differentialRatio = 3.42f,
        antiRollStiffness = 1000f,
        centerOfMassHeight = -0.25f,
        airDrag = 0.45f,
        downforce = 0.6f,
    )

    /** A 150 kg kart: small stiff wheels on short springs, one gear, rear drive, grippy tyres. */
    private val KART = VehiclePresetSpec(
        preset = VehiclePreset.KART,
        mass = 150f,
        chassisHalfExtents = Vector3f(0.65f, 0.12f, 0.95f),
        wheelCount = 4,
        wheelbaseFraction = 0.75f,
        wheelRadius = 0.14f,
        wheelWidth = 0.18f,
        wheelInertia = 0.05f,
        runner = false,
        frontSteers = true,
        frontDriven = false,
        rearDriven = true,
        maxBrakeTorque = 120f,
        maxRearBrakeTorque = 120f,
        maxHandBrakeTorque = 300f,
        suspensionMinLength = 0.05f,
        suspensionMaxLength = 0.12f,
        suspensionFrequency = 3f,
        suspensionDampingRatio = 0.8f,
        longitudinalFriction = mutableListOf(CurvePoint(0f, 0f), CurvePoint(0.08f, 1.3f), CurvePoint(0.25f, 1.1f)),
        lateralFriction = mutableListOf(CurvePoint(0f, 0f), CurvePoint(4f, 1.4f), CurvePoint(20f, 1.1f)),
        maxSteerAngle = 0.4f,
        engine = VehicleEngine(maxTorque = 25f, minRpm = 1500f, maxRpm = 9000f, inertia = 0.05f),
        transmission = VehicleTransmission(
            gearRatios = mutableListOf(1f),
            reverseGearRatios = mutableListOf(-1.5f),
            shiftUpRpm = 8500f,
            shiftDownRpm = 2500f,
        ),
        differentialRatio = 6f,
        antiRollStiffness = 0f,
        centerOfMassHeight = 0f,
        airDrag = 0.3f,
        downforce = 0f,
    )

    /**
     * A 120 kg sled on four runner contacts ([WheelConfig.runner]): it is never driven, slides with the
     * ground's friction along its runners and steers with the front pair.
     */
    private val SLED = VehiclePresetSpec(
        preset = VehiclePreset.SLED,
        mass = 120f,
        chassisHalfExtents = Vector3f(0.5f, 0.15f, 1f),
        wheelCount = 4,
        wheelbaseFraction = 0.8f,
        wheelRadius = 0.1f,
        wheelWidth = 0.1f,
        wheelInertia = 0.9f,
        runner = true,
        frontSteers = true,
        frontDriven = false,
        rearDriven = false,
        maxBrakeTorque = 0f,
        maxRearBrakeTorque = 0f,
        maxHandBrakeTorque = 0f,
        suspensionMinLength = 0.05f,
        suspensionMaxLength = 0.2f,
        suspensionFrequency = 3f,
        suspensionDampingRatio = 0.7f,
        longitudinalFriction = defaultLongitudinalFriction(),
        lateralFriction = defaultLateralFriction(),
        maxSteerAngle = 0.35f,
        engine = VehicleEngine(),
        transmission = VehicleTransmission(),
        differentialRatio = 3.42f,
        antiRollStiffness = 0f,
        centerOfMassHeight = 0f,
        airDrag = 0.3f,
        downforce = 0f,
    )

    private val specs = listOf(CAR, KART, SLED).associateBy { it.preset }

    /** The data of [preset]; a fresh copy, so callers may change it. */
    fun spec(preset: VehiclePreset): VehiclePresetSpec {
        val s = specs.getValue(preset)
        return s.copy(
            chassisHalfExtents = Vector3f(s.chassisHalfExtents),
            longitudinalFriction = LinearCurves.copyOf(s.longitudinalFriction),
            lateralFriction = LinearCurves.copyOf(s.lateralFriction),
            engine = s.engine.copy(torqueCurve = LinearCurves.copyOf(s.engine.torqueCurve)),
            transmission = s.transmission.copy(
                gearRatios = ArrayList(s.transmission.gearRatios),
                reverseGearRatios = ArrayList(s.transmission.reverseGearRatios),
            ),
        )
    }

    /** [create] on a box chassis of the preset's own [VehiclePresetSpec.chassisHalfExtents], centred on the body. */
    fun create(preset: VehiclePreset): VehicleComponent {
        val half = specs.getValue(preset).chassisHalfExtents
        return create(preset, Vector3f(half).negate(), Vector3f(half))
    }

    /**
     * A vehicle of [preset] whose wheels fit a chassis spanning [boundsMin]..[boundsMax] in chassis space (the
     * collider's bounds, +Z forward, +X left). Wheel radii shrink to fit short chassis.
     */
    fun create(preset: VehiclePreset, boundsMin: Vector3f, boundsMax: Vector3f): VehicleComponent {
        val s = spec(preset)
        val length = boundsMax.z - boundsMin.z
        val radius = s.wheelRadius.coerceAtMost(max(WHEEL_RADIUS_MIN.toFloat(), length * 0.25f))
            .coerceIn(WHEEL_RADIUS_MIN.toFloat(), WHEEL_RADIUS_MAX.toFloat())
        val axles = (s.wheelCount + 1) / 2
        val wheels = MutableList(s.wheelCount) { i ->
            val front = i / 2 == 0
            val rear = i / 2 == axles - 1
            WheelConfig(
                radius = radius,
                steerable = front && s.frontSteers,
                driven = !s.runner && ((front && s.frontDriven) || (rear && s.rearDriven)),
                width = s.wheelWidth,
                inertia = s.wheelInertia,
                maxBrakeTorque = if (rear && !front) s.maxRearBrakeTorque else s.maxBrakeTorque,
                maxHandBrakeTorque = if (front && axles > 1) 0f else s.maxHandBrakeTorque,
                suspensionMinLength = s.suspensionMinLength,
                suspensionMaxLength = s.suspensionMaxLength,
                suspensionFrequency = s.suspensionFrequency,
                suspensionDampingRatio = s.suspensionDampingRatio,
                longitudinalFriction = LinearCurves.copyOf(s.longitudinalFriction),
                lateralFriction = LinearCurves.copyOf(s.lateralFriction),
                runner = s.runner,
            )
        }
        val vehicle = VehicleComponent(
            wheels = wheels,
            engine = s.engine,
            transmission = s.transmission,
            differentials = drivenAxles(wheels, s.differentialRatio),
            antiRollBars = if (s.antiRollStiffness > 0f) {
                wheels.indices.chunked(2).filter { it.size == 2 }
                    .mapTo(ArrayList()) { VehicleAntiRollBar(it[0], it[1], s.antiRollStiffness) }
            } else {
                mutableListOf()
            },
            maxSteerAngle = s.maxSteerAngle,
            airDrag = s.airDrag,
            downforce = s.downforce,
        )
        fitWheels(vehicle, boundsMin, boundsMax, s.wheelbaseFraction)
        return vehicle
    }

    /**
     * The `RigidBody3D.centerOfMass` for [preset] on a chassis spanning [boundsMin]..[boundsMax] in chassis space: low
     * enough that the tyres slide before the vehicle tips.
     */
    fun centerOfMass(preset: VehiclePreset, boundsMin: Vector3f, boundsMax: Vector3f): Vector3f = Vector3f(
        (boundsMin.x + boundsMax.x) * 0.5f,
        boundsMin.y + specs.getValue(preset).centerOfMassHeight,
        (boundsMin.z + boundsMax.z) * 0.5f,
    )

    /**
     * Lays out the wheels [vehicle] has (the editor's "Fit wheels to chassis") on a chassis spanning
     * [boundsMin]..[boundsMax] in chassis space: axles of two in wheel order (the -X wheel first, front axle first),
     * spread evenly over [wheelbaseFraction] of the length, mounted at the chassis bottom and inset one wheel width
     * from its sides. An odd last wheel sits on the centre line. Radii and every other setting are kept.
     */
    fun fitWheels(
        vehicle: VehicleComponent,
        boundsMin: Vector3f,
        boundsMax: Vector3f,
        wheelbaseFraction: Float = 0.65f,
    ) {
        val wheels = vehicle.wheels
        if (wheels.isEmpty()) return
        val centerX = (boundsMin.x + boundsMax.x) * 0.5f
        val centerZ = (boundsMin.z + boundsMax.z) * 0.5f
        val halfWidth = (boundsMax.x - boundsMin.x) * 0.5f
        val halfBase = (boundsMax.z - boundsMin.z) * 0.5f * wheelbaseFraction.coerceIn(0f, 1f)
        val axles = (wheels.size + 1) / 2
        for ((i, wheel) in wheels.withIndex()) {
            val axle = i / 2
            val z = if (axles == 1) centerZ else centerZ + halfBase - 2f * halfBase * axle / (axles - 1)
            val alone = i == wheels.size - 1 && i % 2 == 0
            val side = halfWidth - min(wheel.width, halfWidth)
            val x = when {
                alone -> centerX
                i % 2 == 0 -> centerX - side
                else -> centerX + side
            }
            wheel.offset.set(x, boundsMin.y, z)
        }
    }

    /** One differential per axle with a driven wheel, sharing the engine torque evenly. */
    private fun drivenAxles(wheels: List<WheelConfig>, ratio: Float): MutableList<VehicleDifferential> {
        val axles = wheels.indices.chunked(2).filter { axle -> axle.any { wheels[it].driven } }
        return axles.mapTo(ArrayList()) { axle ->
            VehicleDifferential(
                leftWheel = axle[0],
                rightWheel = axle.getOrElse(1) { -1 },
                differentialRatio = ratio,
                engineTorqueRatio = 1f / axles.size,
            )
        }
    }
}
