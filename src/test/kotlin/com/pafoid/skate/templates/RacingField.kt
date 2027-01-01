package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriverSystem
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Vector3f

internal class RacingField(backend: PhysicsBackend, skills: List<Float>) : AutoCloseable {
    class Car(val name: String, skill: Float, position: Vector3f, yawDegrees: Float) {
        val transform = Transform(position).also { it.rotation.y = yawDegrees }
        val body = racingChassis()
        val vehicle = racingVehicle()
        val driver = VehicleDriverComponent(skill = skill, driving = false)
        val go = GameObject(name).addComponent(transform).addComponent(body).addComponent(vehicle).addComponent(driver)
            .addComponent(BoxCollider3D(RacingTemplate.CAR_HALF_EXTENTS)).addComponent(VehicleDriveComponent())

        val position: Vector3f get() = body.getWorldPosition()
        val speed: Float get() = body.linearVelocity.length()
        val upright: Float get() = Vector3f(0f, 1f, 0f).rotate(body.getRotation()).y
        val recovering: Boolean get() = driver.state == VehicleDriverState.RECOVERING
        val surfaces: Set<String?> get() = vehicle.wheelStates.filter { it.grounded }.map { it.contactSurface }.toSet()
    }

    private val scene = RacingTemplate.circuit().also { CollisionMeshes.source = RacingCollision }
    private val world = PhysicsBackends.create(backend)
    private val physics = PhysicsSystem(mockk(relaxed = true), null, world)
    private val drivers = VehicleDriverSystem(physics::teleport)

    val cars: List<Car> = skills.mapIndexed { i, skill ->
        val place = RacingTrack.at(RacingTemplate.START_LINE - ROW * (1 + i / 2))
        val position = place.beside(if (i % 2 == 0) COLUMN else -COLUMN).add(0f, RacingTemplate.START_HEIGHT, 0f)
        Car("Racer_$i", skill, position, Math.toDegrees(place.yaw.toDouble()).toFloat())
    }

    init {
        scene.removeChild(scene.children.single { it.name == RacingTemplate.CAR })
        cars.forEach { scene.addChild(it.go) }
        SystemManager().apply {
            addSystem(drivers)
            addSystem(physics)
            loadScene(scene)
            start()
        }
        scene.start()
        step(SETTLE_STEPS)
        cars.forEach { it.driver.driving = true }
    }

    fun step(count: Int = 1) = repeat(count) {
        drivers.fixedUpdate(RacingDrive.DT)
        physics.fixedUpdate(RacingDrive.DT)
    }

    fun place(car: Car, position: Vector3f, rotation: Vector3f) {
        car.transform.translation.set(position)
        car.transform.rotation.set(rotation)
        car.body.linearVelocity = Vector3f()
        car.body.angularVelocity = Vector3f()
        physics.teleport(car.go)
    }

    override fun close() {
        world.destroy()
        CollisionMeshes.source = CollisionMeshSource.NONE
    }

    private companion object {
        const val ROW = 8f
        const val COLUMN = 3f
        const val SETTLE_STEPS = 60
    }
}
