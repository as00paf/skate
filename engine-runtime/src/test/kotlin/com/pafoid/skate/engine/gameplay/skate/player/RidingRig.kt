package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.groundStateOf
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f

/** A rider on his board among [solids], on [backend]; he starts standing at [start]. */
internal class RidingRig(backend: PhysicsBackend, solids: List<GameObject>, start: Vector3f) {
    val world: IPhysics3D = PhysicsBackends.create(backend)
    private val manager = SystemManager()
    val rider = GameObject("Skater")
    val body get() = rider.requireComponent<RigidBody3D>()
    val skate get() = rider.skater.skate
    val move get() = rider.requireComponent<InputStateComponent>().moveDirection
    val feet: Vector3f get() = body.getWorldPosition()

    /** Along the ground. */
    val speed: Float get() = rider.skater.rider.surface.speed(body.linearVelocity)

    init {
        val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        manager.addSystem(physics)
        manager.addSystem(PhysicsFrameSystem(physics))
        manager.addSystem(GroundProbeSystem(physics.groundQueries))
        CharacterSystemsChain(cameras).systems.forEach(manager::addSystem)
        manager.start()
        val config = SkateControllerConfig()
        rider.addComponent(Transform(start))
            .addComponent(riderBody())
            .addComponent(CapsuleCollider3D(radius = 0.2f, height = 1.42f, offset = Vector3f(0f, 0.91f, 0f)))
            .addComponent(InputStateComponent(source = InputSource.NONE))
            .addComponent(PlayerController())
            .addComponent(groundStateOf(config.onFoot.ground))
        rider.withSkateComponents(config)
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            solids.forEach(::addChild)
            addChild(rider)
            addChild(GameObject(config.mount.targetName).addComponent(Transform()))
        }
        manager.loadScene(scene)
        scene.isRunning = true
        rider.skater.mounted = true
    }

    private fun riderBody() = RigidBody3D(180f).apply {
        useCCD = true
        friction = RIDING_FRICTION
        linearDamping = 0.2f
    }

    fun place(at: Vector3f, yaw: Float, velocity: Vector3f) {
        body.rawBody.orFail().setLocation(Vector3f(at))
        body.setRotation(Quaternionf().rotateY(Math.toRadians(yaw.toDouble()).toFloat()))
        body.linearVelocity = velocity
    }

    fun frame() = manager.update(DT)

    companion object {
        const val DT = 1f / 60f

        /** Only the rules hold him, not his body. */
        private const val RIDING_FRICTION = 0f

        fun solid(name: String, at: Vector3f, pitch: Float = 0f) = GameObject(name)
            .addComponent(Transform(at, Vector3f(1f), Vector3f(pitch, 0f, 0f)))
            .addComponent(RigidBody3D(0f, BodyType.Static))
    }
}
