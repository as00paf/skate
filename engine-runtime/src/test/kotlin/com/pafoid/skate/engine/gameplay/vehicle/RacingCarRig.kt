package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleEngine
import com.pafoid.skate.engine.ecs.components.VehicleTransmission
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f

/** A car like the Racing template's, on level tiles of 200 m whose surface gives full grip. */
internal class RacingCarRig(
    backend: PhysicsBackend,
    config: VehicleDriveConfig? = VehicleDriveConfig(),
    val vehicle: VehicleComponent = racingVehicle(),
    mass: Float = 1500f,
    centerOfMassY: Float = -0.45f,
) {
    val body = RigidBody3D(mass).apply {
        friction = 0.5f
        angularDamping = 0.1f
        centerOfMass.set(0f, centerOfMassY, 0f)
    }
    val scene = Scene()
    private val system: PhysicsSystem

    init {
        for (x in -1..1) for (z in -1..14) {
            scene.addChild(
                GameObject("Ground $x $z").apply {
                    addComponent(Transform().apply { translation.set(200f * x, -0.5f, 200f * z) })
                    addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = 1f })
                    addComponent(BoxCollider3D(Vector3f(100f, 0.5f, 100f)))
                },
            )
        }
        scene.addChild(
            GameObject("Car").apply {
                addComponent(Transform().apply { translation.set(0f, 1f, 0f) })
                addComponent(body)
                addComponent(BoxCollider3D(Vector3f(0.9f, 0.3f, 2f)))
                addComponent(vehicle)
                config?.let { addComponent(VehicleDriveComponent(it)) }
            },
        )
        system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        step(1.5f)
    }

    val speed: Float get() = body.linearVelocity.length()

    val upright: Float get() = rotated(0f, 1f, 0f).y

    fun rotated(x: Float, y: Float, z: Float): Vector3f =
        Vector3f(x, y, z).rotate(body.rawBody.orFail().getRotation(Quaternionf()))

    /** Steps [seconds] at 60 Hz, or until [until] is true after a step; returns the time taken. */
    fun step(seconds: Float, until: () -> Boolean = { false }): Float {
        var steps = 0
        while (steps < seconds * 60f) {
            system.fixedUpdate(1f / 60f)
            steps++
            if (until()) break
        }
        return steps / 60f
    }

    /** Puts the car's transform where the last step left its body, as a rendered frame does. */
    fun showFrame() = system.onFrame(1f / 60f, 1f)

    fun position(): Vector3f = body.rawBody.orFail().getLocation(Vector3f())

    /** Drives the car up to [kmh], then lifts off the throttle. */
    fun rollAt(kmh: Float) {
        vehicle.throttle = 1f
        step(60f) { speed * 3.6f >= kmh }
        vehicle.throttle = 0f
    }
}

internal fun racingVehicle(): VehicleComponent = VehicleComponent(
    engine = VehicleEngine(maxTorque = 535f),
    transmission = VehicleTransmission(
        gearRatios = mutableListOf(2.4f, 1.75f, 1.4f, 1.18f, 1.03f),
        switchTime = 0.08f,
        clutchReleaseTime = 0.12f,
        switchLatency = 0.3f,
        shiftUpRpm = 5500f,
        shiftDownRpm = 2200f,
    ),
    antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 60f), VehicleAntiRollBar(2, 3, 40f)),
    airDrag = 1f,
    downforce = 0.8f,
).apply {
    wheels.forEachIndexed { i, wheel ->
        wheel.offset.y = -0.2f
        wheel.suspensionFrequency = 1.5f
        wheel.suspensionDampingRatio = 0.7f
        wheel.inertia = 1.4f
        wheel.longitudinalFriction[0].y = 1.1f
        wheel.maxBrakeTorque = if (i < 2) 2500f else 900f
    }
}
