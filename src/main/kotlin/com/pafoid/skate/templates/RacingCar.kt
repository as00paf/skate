package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission

private const val FRONT_WHEELS = 2
private const val REAR_LEFT = 2
private const val REAR_RIGHT = 3

private const val REAR_LIMITED_SLIP = 5f

private const val TYRE_PULL = 1.2f
private const val TYRE_CORNERING = 1.1f

internal fun racingChassis() = RigidBody3D(RacingTemplate.CAR_MASS).apply {
    friction = 0.5f
    angularDamping = 0.1f
    centerOfMass.set(0f, -0.45f, 0f)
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
    differentials = mutableListOf(VehicleDifferential(REAR_LEFT, REAR_RIGHT, limitedSlipRatio = REAR_LIMITED_SLIP)),
    antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 60f), VehicleAntiRollBar(2, 3, 40f)),
    airDrag = 0.32f,
    downforce = 0.8f,
    surfaceGrip = true,
).apply {
    wheels.forEachIndexed { i, wheel ->
        wheel.offset.y = -0.2f
        wheel.suspensionFrequency = 1.5f
        wheel.suspensionDampingRatio = 0.7f
        wheel.inertia = 1.4f
        wheel.longitudinalFriction[0].y = 1.1f
        wheel.longitudinalFriction.forEach { it.y *= TYRE_PULL }
        wheel.lateralFriction.forEach { it.y *= TYRE_CORNERING }
        wheel.maxBrakeTorque = if (i < FRONT_WHEELS) 2500f else 900f
    }
}
