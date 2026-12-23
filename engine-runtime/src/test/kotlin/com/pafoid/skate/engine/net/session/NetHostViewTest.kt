package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What the host's screen shows of a car another player drives, with the host's physics and its frame blending. */
class NetHostViewTest {
    private val world = SessionWorld()
    private val scene = Scene("Track")

    private val entities = object : NetEntities {
        override fun spawn(prefabId: String): GameObject = GameObject(prefabId).also {
            it.addComponent(Transform())
            it.addComponent(NetworkIdentity(prefabId = prefabId, authority = NetAuthority.OWNER))
            it.addComponent(RigidBody3D(1f, BodyType.Dynamic))
            it.addComponent(BoxCollider3D(Vector3f(0.5f)))
            scene.addChild(it)
        }
        override fun despawn(go: GameObject) = scene.removeChild(go).let { }
        override fun sceneObjects(): List<GameObject> = emptyList()
    }

    private val host = NetSession(
        NoOpPlatformServices("host"),
        NetWorld(loadScene = { _, _ -> false }, entities = entities),
        config = { NetConfig() },
        transports = NetTransports(direct = { world.net.createTransport() }),
    )

    private val systems = SystemManager().apply {
        val physics = PhysicsSystem(null, physics3d = SimplePhysics3D())
        addSystem(physics)
        addSystem(PhysicsFrameSystem(physics))
        addSystem(NetSessionSystem(host) { world.net.nowMs })
        start()
        loadScene(scene)
        scene.isRunning = true
    }

    private fun frame() {
        world.step()
        systems.update(systems.fixedTimeStep)
    }

    @Test
    fun OwnedCar_MovesSmoothlyOnTheHostsScreen() {
        assertTrue(host.host())
        val alice = world.peer("alice")
        assertTrue(alice.session.joinAddress("192.168.1.20"))
        val bob = world.peer("bob")
        assertTrue(bob.session.joinAddress("192.168.1.20"))
        repeat(30) { frame() }
        val car = assertNotNull(host.objects.spawn("car", owner = 1))
        repeat(10) { frame() }
        val driven = alice.world.spawned.single()

        val shown = List(DRIVEN_FRAMES) {
            alice.world.drive(driven, STEP)
            frame()
            car.x()
        }
        val steps = shown.drop(SETTLE_FRAMES).zipWithNext { a, b -> b - a }

        assertTrue(steps.all { it in STEP * 0.5f..STEP * 1.5f }, "metres per frame: $steps")
        assertEquals(driven.x(), shown.last(), STEP * 8, "and it keeps up with its owner")
        assertEquals(driven.x(), bob.world.spawned.single().x(), STEP * 20, "the other player sees it too")
    }

    private companion object {
        const val STEP = 0.1f
        const val SETTLE_FRAMES = 20
        const val DRIVEN_FRAMES = 140
    }
}
