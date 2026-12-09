package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * A character nav agent with real Bullet physics: the Navigation bakes the floor, a 14.5 degree ramp and a platform
 * 1.5 m up at Play, and the walker, driven only by its agent through the AI input, walks the path up the ramp onto
 * the platform, with the engine's ground probe, locomotion and motion systems.
 */
class NavAgentRampBulletTest {

    private var world: IPhysics3D? = null
    private val dt = 1f / 60f

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun box(name: String, center: Vector3f, half: Vector3f, pitchDeg: Float = 0f) = GameObject(name)
        .addComponent(Transform(center).also { it.rotation.x = pitchDeg })
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(half))

    @Test
    fun AWalker_FollowsItsPath_UpARamp_OntoAPlatform() {
        val physicsWorld = PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, physicsWorld)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val navigation = NavigationSystem { physics.queries }
        val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(navigation)
            addSystem(NavAgentSystem(navigation))
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterMotionSystem())
            start()
        }
        // The ramp: 6 m long, rising 1.5 m toward +Z (a negative pitch lifts the +Z end), its top face from the floor
        // at z 0.2 to the platform's edge at z 6.
        val rise = 1.5f
        val length = 6f
        val angle = asin(rise / length)
        val thickness = 0.1f
        val rampCenter = Vector3f(0f, rise / 2f - thickness * cos(angle), 6f - length / 2f * cos(angle) + thickness * sin(angle))
        val walker = GameObject("Walker")
            .addComponent(Transform(Vector3f(0f, 0.05f, -6f)))
            .addComponent(CharacterBody3D())
            .addComponent(InputStateComponent(source = InputSource.AI))
            .addComponent(PlayerController())
            .addComponent(GroundStateComponent())
            .addComponent(LocomotionComponent())
            .addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, stoppingDistance = 0.4f))
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(15f, 0.5f, 15f)))
            addChild(box("Ramp", rampCenter, Vector3f(1.5f, thickness, length / 2f), pitchDeg = -Math.toDegrees(angle.toDouble()).toFloat()))
            addChild(box("Platform", Vector3f(0f, rise / 2f, 8f), Vector3f(2f, rise / 2f, 2f)))
            addChild(GameObject("Navigation").addComponent(Transform(Vector3f(0f, 1f, 0f)))
                .addComponent(NavigationComponent(size = Vector3f(24f, 8f, 24f))))
            addChild(walker)
        }
        manager.loadScene(scene)
        scene.isRunning = true
        val agent = walker.getComponent<NavAgentComponent>()!!
        val body = walker.getComponent<CharacterBody3D>()!!
        repeat(30) { manager.update(dt) }
        val grid = scene.findFirstByName("Navigation")!!.getComponent<NavigationComponent>()!!.grid!!
        assertTrue(grid.isWalkable(Vector3f(0f, 0.75f, 3.1f)), "the ramp is baked walkable")
        assertTrue(grid.isWalkable(Vector3f(0f, 1.5f, 8f)), "and the platform")

        val goal = Vector3f(0f, 1.5f, 8.5f)
        agent.setDestination(goal)
        var top = 0f
        var steps = 0
        val trace = StringBuilder()
        while (!agent.arrived && steps++ < (25f / dt).toInt()) {
            manager.update(dt)
            val p = body.getWorldPosition()
            top = maxOf(top, p.y)
            if (steps % 15 == 0) trace.append("%.2f,%.2f ".format(p.y, p.z))
        }
        repeat(60) { manager.update(dt) }
        trace.append("| settled ${body.getWorldPosition()} ground ${walker.getComponent<GroundStateComponent>()!!.ground}")
        val feet = body.getWorldPosition()
        assertEquals(NavAgentStatus.ARRIVED, agent.status, "arrived: feet $feet, path ${agent.state.path?.points}")
        assertEquals(1.5f, body.getWorldPosition().y, 0.2f, "standing on the platform: $trace")
        assertTrue(feet.z > 6f, "past the ramp's top: $feet")
        assertTrue(Vector3f(feet.x, 0f, feet.z).distance(Vector3f(goal.x, 0f, goal.z)) <= 0.5f)
        assertTrue(top < 2.2f, "walked up, no launch: top $top")
    }
}
