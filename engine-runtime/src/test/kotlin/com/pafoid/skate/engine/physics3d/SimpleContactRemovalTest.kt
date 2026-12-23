package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A contact listener may remove bodies while SimplePhysics3D reports a step's contacts. */
class SimpleContactRemovalTest {

    private val physics = SimplePhysics3D().apply { setGravity(Vector3f()) }
    private val dt = 1f / 60f
    private val exits = mutableListOf<String>()
    private var onEnter: (GameObject) -> Unit = {}
    private var onExit: (GameObject) -> Unit = {}

    init {
        physics.contactListener = object : PhysicsContactListener {
            override fun onCollisionStarted(
                a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float,
            ) = Unit
            override fun onTriggerEnter(trigger: GameObject, other: GameObject) = onEnter(other)
            override fun onTriggerExit(trigger: GameObject, other: GameObject) {
                exits += other.name
                onExit(other)
            }
        }
    }

    private fun box(name: String, at: Vector3f, mass: Float, trigger: Boolean = false) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)))
        addComponent(RigidBody3D(mass).also { it.isTrigger = trigger })
        addComponent(BoxCollider3D(Vector3f(0.5f)))
    }.also { physics.add(it) }

    private fun moveAway(go: GameObject, x: Float) {
        go.requireComponent<RigidBody3D>().rawBody.orFail().setLocation(Vector3f(x, 0f, 0f))
    }

    @Test
    fun listenerRemovesABodyWhileExitsAreReported_TheRemovedBodyReportsNothing() {
        box("Zone", Vector3f(), 0f, trigger = true)
        val a = box("A", Vector3f(0f, 0.2f, 0f), 1f)
        val b = box("B", Vector3f(0f, -0.2f, 0f), 1f)
        physics.step(dt)
        val all = listOf(a, b)
        onExit = { left -> all.filter { it !== left }.forEach(physics::remove) }

        moveAway(a, 20f)
        moveAway(b, -20f)
        physics.step(dt)
        physics.step(dt)

        assertEquals(1, exits.size, "only the first body to leave reports an exit: $exits")
    }

    @Test
    fun bodyRemovedWhenItEntersATrigger_ReportsNoExitLater() {
        box("Zone", Vector3f(), 0f, trigger = true)
        val coin = box("Coin", Vector3f(0f, 0.2f, 0f), 1f)
        onEnter = { physics.remove(it) }

        repeat(3) { physics.step(dt) }

        assertEquals(emptyList<String>(), exits)
        assertEquals(null, coin.requireComponent<RigidBody3D>().rawBody)
    }
}
