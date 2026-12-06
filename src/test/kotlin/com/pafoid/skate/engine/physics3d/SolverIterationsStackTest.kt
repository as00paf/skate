package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * PHY-40: solver iterations change the simulation. The Feature Showcase's ten-box solver tower (same boxes and gaps)
 * stands at the default iterations and collapses at 1, on every backend with a solver.
 */
class SolverIterationsStackTest {

    private val worlds = mutableListOf<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    /** The top box's horizontal drift from the tower's axis after 10 s at [iterations]. */
    private fun topDrift(backend: PhysicsBackend, iterations: Int): Float {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        world.solverIterations = iterations
        world.add(GameObject("Floor").apply {
            addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
            addComponent(RigidBody3D(0f).apply { bodyType = BodyType.Static })
            addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
        })
        val boxes = (0 until 10).map { i ->
            GameObject("Box_$i").apply {
                addComponent(Transform().apply { translation.set(0f, 0.5f + i * 1.1f, 0f); scale.set(0.5f) })
                addComponent(RigidBody3D(1f))
                addComponent(BoxCollider3D(Vector3f(1f)))
            }.also(world::add)
        }
        repeat(600) { world.step(1f / 60f) }
        val top = boxes.last().getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f())
        return kotlin.math.hypot(top.x, top.z)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun tallStack_StandsAtTheDefault_AndCollapsesWithOneIteration(backend: PhysicsBackend) {
        val standing = topDrift(backend, SolverIterations.DEFAULT)
        val collapsed = topDrift(backend, 1)
        assertTrue(standing < 0.25f, "$backend tower should stand at ${SolverIterations.DEFAULT} iterations: drift $standing m")
        assertTrue(collapsed > 2f, "$backend tower should collapse at 1 iteration: drift $collapsed m")
    }
}
