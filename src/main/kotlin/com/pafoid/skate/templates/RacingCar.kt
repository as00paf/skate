package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import org.joml.Vector3f

private const val FRONT_WHEELS = 2

internal enum class RacingRival(val skill: Float, val en: String, val fr: String) {
    BLUE(0.45f, "Blue", "Bleue"),
    GREEN(0.3f, "Green", "Verte"),
    WHITE(0.6f, "White", "Blanche"),
    PURPLE(0.7f, "Purple", "Violette"),
    RED(0.8f, "Red", "Rouge"),
    ;

    val car: String get() = "Car_$en"
    val model: String get() = "${RacingModels.CAR}_$en"
    val nameKey: String get() = "racing.car.${en.lowercase()}"
}

internal const val CAR_SCALE = 1.1f
internal const val WHEEL_RADIUS = 0.26f * CAR_SCALE
private const val WHEEL_WIDTH = 0.189f * CAR_SCALE
private const val MOUNT_HEIGHT = -0.2f

private val HUBS = listOf(-0.714f to 1.188f, 0.72f to 1.188f, -0.687f to -1.255f, 0.692f to -1.255f)

internal const val GROUND_BELOW_CAR = 0.876f

private const val HAND_BRAKE = 0.82f
private const val TYRE_PULL = 1.2f
private const val TYRE_CORNERING = 1.1f

internal fun racingChassis() = RigidBody3D(RacingTemplate.CAR_MASS).apply {
    friction = 0.5f
    angularDamping = 0.1f
    centerOfMass.set(0f, -0.39f, 0f)
}

internal fun racingVehicle(): VehicleComponent = VehicleComponent(
    engine = VehicleEngine(maxTorque = 580f),
    transmission = VehicleTransmission(
        gearRatios = mutableListOf(2.4f, 1.75f, 1.4f, 1.18f, 1.03f),
        switchTime = 0.08f,
        clutchReleaseTime = 0.12f,
        switchLatency = 0.3f,
        shiftUpRpm = 5500f,
        shiftDownRpm = 2200f,
    ),
    antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 60f), VehicleAntiRollBar(2, 3, 40f)),
    differentials = mutableListOf(VehicleDifferential(2, 3, differentialRatio = 2.8f)),
    airDrag = 0.32f,
    downforce = 0.8f,
    surfaceGrip = true,
).apply {
    wheels.forEachIndexed { i, wheel ->
        val (x, z) = HUBS[i]
        wheel.offset.set(Vector3f(x, 0f, z).mul(CAR_SCALE)).y = MOUNT_HEIGHT
        wheel.radius = WHEEL_RADIUS
        wheel.width = WHEEL_WIDTH
        wheel.suspensionFrequency = 1.5f
        wheel.suspensionDampingRatio = 0.7f
        wheel.inertia = 0.94f
        wheel.longitudinalFriction[0].y = 1.1f
        wheel.longitudinalFriction.forEach { it.y *= TYRE_PULL }
        wheel.lateralFriction.forEach { it.y *= TYRE_CORNERING }
        wheel.maxHandBrakeTorque *= HAND_BRAKE
        wheel.maxBrakeTorque = if (i < FRONT_WHEELS) 2040f else 735f
    }
}
