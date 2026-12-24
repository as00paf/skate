package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.vehicle.TyreEffectsSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.marks.MarkKind
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f

internal class RacingDrive(
    backend: PhysicsBackend,
    start: Vector3f = RacingTemplate.START,
) : AutoCloseable {
    private val scene = RacingTemplate.circuit()
    private val car = scene.children.single { it.name == RacingTemplate.CAR }
    private val carTransform = requireNotNull(car.getComponent<Transform>())
    private val world = PhysicsBackends.create(backend)
    private val physics = PhysicsSystem(mockk(relaxed = true), null, world)
    private val transforms = TransformSystem()
    private val tyreEffects = TyreEffectsSystem()

    val body = requireNotNull(car.getComponent<RigidBody3D>())
    val vehicle = requireNotNull(car.getComponent<VehicleComponent>())
    val position: Vector3f get() = body.getWorldPosition()
    val speed: Float get() = body.linearVelocity.length()

    val wheelSurfaces: Set<String?>
        get() = vehicle.wheelStates.filter { it.grounded }.map { it.contactSurface }.toSet()

    val skidMarks: Int get() = scene.surfaceMarks.segmentCount(MarkKind.SKID)

    val smokingWheels: Int get() = scene.children.count { it.name.startsWith(TyreEffectsSystem.SMOKE_NAME) }

    init {
        carTransform.translation.set(start)
        SystemManager().apply {
            addSystem(physics)
            addSystem(tyreEffects)
            loadScene(scene)
            start()
        }
        scene.start()
        step(SETTLE_STEPS)
    }

    fun rotated(x: Float, y: Float, z: Float): Vector3f =
        Vector3f(x, y, z).rotate(requireNotNull(body.rawBody).getRotation(Quaternionf()))

    fun step(count: Int = 1) = repeat(count) {
        physics.fixedUpdate(DT)
        tyreEffects.fixedUpdate(DT)
        physics.onFrame(DT, 1f)
        transforms.updateTransform(carTransform)
    }

    override fun close() = world.destroy()

    companion object {
        const val DT = 1f / 60f
        private const val SETTLE_STEPS = 60
    }
}
