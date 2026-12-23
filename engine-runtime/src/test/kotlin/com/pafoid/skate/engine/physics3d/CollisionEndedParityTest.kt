package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** Every backend reports a pair once when it stops touching, and nothing when a touching body is removed. */
class CollisionEndedParityTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE
    }

    private lateinit var physics: IPhysics3D
    private val dt = 1f / 60f
    private val started = mutableListOf<Set<String>>()
    private val ended = mutableListOf<Set<String>>()

    private fun use(backend: PhysicsBackend) {
        physics = PhysicsBackends.create(backend)
        physics.setGravity(Vector3f(0f, -9.81f, 0f))
        physics.contactListener = object : PhysicsContactListener {
            override fun onCollisionStarted(
                a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float,
            ) {
                started += setOf(a.name, b.name)
            }
            override fun onCollisionEnded(a: GameObject, b: GameObject) {
                ended += setOf(a.name, b.name)
            }
            override fun onTriggerEnter(trigger: GameObject, other: GameObject) = Unit
            override fun onTriggerExit(trigger: GameObject, other: GameObject) = Unit
        }
    }

    @AfterEach
    fun tearDown() {
        if (::physics.isInitialized) physics.destroy()
    }

    private fun box(name: String, at: Vector3f, half: Vector3f, mass: Float) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass))
        addComponent(BoxCollider3D(Vector3f(half)))
    }.also { physics.add(it) }

    private fun dropCrate(): GameObject {
        box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(10f, 0.5f, 10f), 0f)
        val crate = box("Crate", Vector3f(0f, 1.2f, 0f), Vector3f(0.5f), 10f)
        repeat(40) { physics.step(dt) }
        return crate
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun crateLaunchedOffTheFloor_ReportsTheEndOnce(backend: PhysicsBackend) {
        use(backend)
        val crate = dropCrate()
        assertEquals(listOf(setOf("Crate", "Floor")), started, "$backend: landed")
        assertEquals(emptyList<Set<String>>(), ended, "$backend: still touching")

        crate.requireComponent<RigidBody3D>().linearVelocity = Vector3f(0f, 8f, 0f)
        repeat(20) { physics.step(dt) }

        assertEquals(listOf(setOf("Crate", "Floor")), ended, "$backend: left the floor")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun removedCrate_ReportsNoEnd(backend: PhysicsBackend) {
        use(backend)
        val crate = dropCrate()

        physics.remove(crate)
        repeat(5) { physics.step(dt) }

        assertEquals(emptyList<Set<String>>(), ended, backend.name)
    }
}
