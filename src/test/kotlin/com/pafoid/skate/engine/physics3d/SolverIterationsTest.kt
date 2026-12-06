package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.physics3d.simple.SimplePhysics3D
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.api.Test

/** PHY-40: solver iterations reach each backend's solver, clamped to the factory's range. */
class SolverIterationsTest {

    private val worlds = mutableListOf<IPhysics3D>()

    @AfterEach
    fun tearDown() {
        worlds.forEach { it.destroy() }
        Physics3DFactory.solverIterations = SolverIterations.DEFAULT
    }

    private fun world(backend: PhysicsBackend) = PhysicsBackends.create(backend).also { worlds += it }

    @Test
    fun factory_ClampsToTheSupportedRange() {
        Physics3DFactory.solverIterations = 0
        assertEquals(SolverIterations.MIN, Physics3DFactory.solverIterations)
        Physics3DFactory.solverIterations = 10_000
        assertEquals(SolverIterations.MAX, Physics3DFactory.solverIterations)
    }

    @ParameterizedTest
    @EnumSource(value = PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun newWorld_StartsWithTheBackendsDefault(backend: PhysicsBackend) {
        assertEquals(SolverIterations.DEFAULT, world(backend).solverIterations)
    }

    @ParameterizedTest
    @EnumSource(value = PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun newWorld_TakesTheFactorysIterations(backend: PhysicsBackend) {
        Physics3DFactory.solverIterations = 30
        assertEquals(30, world(backend).solverIterations)
    }

    @ParameterizedTest
    @EnumSource(value = PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun setter_ChangesAndClampsTheIterations(backend: PhysicsBackend) {
        val world = world(backend)
        world.solverIterations = 7
        assertEquals(7, world.solverIterations)
        world.solverIterations = -3
        assertEquals(SolverIterations.MIN, world.solverIterations)
    }

    @Test
    fun simple_HasNoSolverAndIgnoresTheSetting() {
        val world = SimplePhysics3D().also { worlds += it }
        world.solverIterations = 50
        assertEquals(0, world.solverIterations)
    }
}
