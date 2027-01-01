package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.deltaDegrees
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.vehicle.TyreEffectsSystem
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriverSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.ModelCollisionMeshSource
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.marks.MarkKind
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import java.nio.file.Files
import kotlin.math.abs

internal class RacingDrive(
    backend: PhysicsBackend,
    start: Vector3f = RacingTemplate.START,
    headingDegrees: Float = 0f,
    skill: Float? = null,
) : AutoCloseable {
    private val scene = RacingTemplate.circuit().also { CollisionMeshes.source = RacingCollision }
    private val car = scene.children.single { it.name == RacingTemplate.CAR }
    private val carTransform = requireNotNull(car.getComponent<Transform>())
    private val world = PhysicsBackends.create(backend)
    private val events = EventSystem()
    private val physics = PhysicsSystem(mockk(relaxed = true), events, world)
    private val followCamera = FollowCameraSystem(eventSystem = events, playerSettings = { CameraSettings.DEFAULT })
    private val view = requireNotNull(scene.children.single { it.name == "Camera" }.getComponent<Transform>())
    private val transforms = TransformSystem()
    private val drivers = VehicleDriverSystem(physics::teleport)
    private val tyreEffects = TyreEffectsSystem()

    val body = requireNotNull(car.getComponent<RigidBody3D>())
    val vehicle = requireNotNull(car.getComponent<VehicleComponent>())
    val driver: VehicleDriverComponent? get() = car.getComponent()
    val position: Vector3f get() = body.getWorldPosition()
    val speed: Float get() = body.linearVelocity.length()

    val heading: Float
        get() = Math.toDegrees(MotionMath.yawOfRotation(body.getRotation()).toDouble()).toFloat()

    val cameraOffBehind: Float
        get() {
            val away = Vector3f(position).sub(view.translation)
            return abs(deltaDegrees(heading, Math.toDegrees(MotionMath.yawOfDirection(away).toDouble()).toFloat()))
        }

    val wheelSurfaces: Set<String?>
        get() = vehicle.wheelStates.filter { it.grounded }.map { it.contactSurface }.toSet()

    val skidMarks: Int get() = scene.surfaceMarks.segmentCount(MarkKind.SKID)

    val smokingWheels: Int get() = scene.children.count { it.name.startsWith(TyreEffectsSystem.SMOKE_NAME) }

    init {
        carTransform.translation.set(start)
        carTransform.rotation.set(0f, headingDegrees, 0f)
        SystemManager().apply {
            addSystem(drivers)
            addSystem(physics)
            addSystem(tyreEffects)
            addSystem(followCamera)
            loadScene(scene)
            start()
        }
        scene.start()
        step(SETTLE_STEPS)
        skill?.let { car.addComponent(VehicleDriverComponent(skill = it)) }
    }

    fun rotated(x: Float, y: Float, z: Float): Vector3f =
        Vector3f(x, y, z).rotate(requireNotNull(body.rawBody).getRotation(Quaternionf()))

    fun step(count: Int = 1) = repeat(count) {
        drivers.fixedUpdate(DT)
        physics.fixedUpdate(DT)
        tyreEffects.fixedUpdate(DT)
        physics.onFrame(DT, 1f)
        followCamera.update(DT)
        transforms.updateTransform(carTransform)
    }

    fun teleport(position: Vector3f, headingDegrees: Float) {
        carTransform.translation.set(position)
        carTransform.rotation.set(0f, headingDegrees, 0f)
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
        physics.teleport(car)
    }

    override fun close() {
        world.destroy()
        CollisionMeshes.source = CollisionMeshSource.NONE
    }

    companion object {
        const val DT = 1f / 60f
        private const val SETTLE_STEPS = 60
    }
}

internal object RacingCollision : CollisionMeshSource {
    private val meshes: Map<String, ColliderShape.TriangleMesh> by lazy {
        val folder = Files.createTempDirectory("racing").toFile()
        try {
            RacingRoad.parts().filter { it.surface != null }.associate { part ->
                val file = folder.resolve("${part.name}.obj").also(part.mesh::write)
                part.name to ModelCollisionMeshSource.readModel(file.path)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    override fun load(reference: String) = meshes[reference]
}
