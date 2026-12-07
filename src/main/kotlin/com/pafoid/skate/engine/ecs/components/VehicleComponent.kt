package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector3f

/** Smallest and largest wheel radius the inspector allows, in metres (PHY-39). */
const val WHEEL_RADIUS_MIN = 0.05
const val WHEEL_RADIUS_MAX = 3.0

/** One wheel of a [VehicleComponent]; [offset] is the suspension mount in chassis space (+Y up, +Z forward, +X right). */
@Serializable
data class WheelConfig(
    @Contextual val offset: Vector3f = Vector3f(),
    @field:Range(min = WHEEL_RADIUS_MIN, max = WHEEL_RADIUS_MAX, step = 0.01)
    var radius: Float = 0.35f,
    var steerable: Boolean = false,
    var driven: Boolean = false,
)

/** What a wheel did during the last fixed step; read-only, for visuals and audio. */
class WheelState {
    var grounded = false
    var compression = 0f
    var steerAngle = 0f
    var load = 0f
}

/**
 * Raycast vehicle: a [RigidBody3D] chassis held up by spring/damper rays, driven and steered by forces at the wheels.
 * Works with any physics backend (only ray queries and impulses are used). Game code sets [throttle], [steering] and
 * [brake] every frame; `PhysicsSystem` applies the forces each fixed step. Forces are in newtons, angles in radians.
 */
@Serializable
data class VehicleComponent(
    val wheels: MutableList<WheelConfig> = mutableListOf(
        WheelConfig(Vector3f(-0.8f, -0.3f, 1.2f), steerable = true),
        WheelConfig(Vector3f(0.8f, -0.3f, 1.2f), steerable = true),
        WheelConfig(Vector3f(-0.8f, -0.3f, -1.2f), driven = true),
        WheelConfig(Vector3f(0.8f, -0.3f, -1.2f), driven = true),
    ),
    @field:Range(min = 0.01, max = 5.0, step = 0.01)
    var suspensionRestLength: Float = 0.4f,
    @field:Range(min = 0.0, max = 1000000.0, step = 100.0)
    var springStiffness: Float = 20000f,
    @field:Range(min = 0.0, max = 100000.0, step = 10.0)
    var springDamping: Float = 2500f,
    @field:Range(min = 0.0, max = 1000000.0, step = 100.0)
    var maxSuspensionForce: Float = 40000f,
    @field:Range(min = 0.0, max = 1000000.0, step = 100.0)
    var maxEngineForce: Float = 6000f,
    @field:Range(min = 0.0, max = 1000000.0, step = 100.0)
    var maxBrakeForce: Float = 8000f,
    @field:Range(min = 0.0, max = 1.5, step = 0.01)
    var maxSteerAngle: Float = 0.5f,
    @field:Range(min = 0.0, max = 10.0, step = 0.01)
    var tyreFriction: Float = 1.2f,
) : Component() {
    /** -1 (reverse) to 1 (full forward). */
    @Transient
    var throttle = 0f

    /** -1 (left) to 1 (right). */
    @Transient
    var steering = 0f

    /** 0 to 1. */
    @Transient
    var brake = 0f

    @Transient
    var wheelStates: List<WheelState> = emptyList()
        internal set
}
