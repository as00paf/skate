package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The bake on fake worlds: floors, slopes, headroom, erosion, static only. */
class NavBakerTest {

    private val world = FakeNavWorld()

    private fun bake(half: Float = 5f, radius: Float = 0.35f) = NavBaker.bake(settings(half, radius = radius), world, world.isStatic)

    @Test
    fun Floor_IsWalkable_ExceptARimOfTheAgentRadius() {
        world.floor(5f)
        val grid = bake()
        assertEquals(40, grid.sizeX)
        assertEquals(40 * 40, world.raysCast, "one ray per column")
        assertTrue(grid.isWalkable(Vector3f(0f, 0f, 0f)))
        assertTrue(grid.isWalkable(Vector3f(4.6f, 0f, 0f)), "a cell's width in from the edge")
        assertFalse(grid.isWalkable(Vector3f(4.9f, 0f, 0f)), "the edge cell: the agent's body would hang over")
        assertEquals(38 * 38, grid.walkableCount)
    }

    @Test
    fun AWiderAgent_ErodesMoreOfTheFloor() {
        world.floor(5f)
        assertEquals(36 * 36, bake(radius = 0.6f).walkableCount)
        assertEquals(40 * 40, NavBaker.bake(settings(5f, radius = 0.1f), world, world.isStatic).walkableCount)
    }

    @Test
    fun AWall_IsNotWalkable_NorTheFloorBesideIt_NorItsNarrowTop() {
        world.floor(5f)
        world.box(-0.25f, 0f, -5f, 0.25f, 2f, 3f)
        val grid = bake()
        assertFalse(grid.isWalkable(Vector3f(0f, 0f, 0f)), "under the wall")
        assertFalse(grid.isWalkable(Vector3f(0f, 2f, 0f)), "a 0.5 m wall top is narrower than the agent")
        assertFalse(grid.isWalkable(Vector3f(0.35f, 0f, 0f)), "against the wall")
        assertTrue(grid.isWalkable(Vector3f(0.7f, 0f, 0f)))
        assertTrue(grid.isWalkable(Vector3f(0f, 0f, 4f)), "the gap past the wall's end")
    }

    @Test
    fun ALowCeiling_BlocksTheFloorUnderIt_ButItsTopIsAFloor() {
        world.floor(5f)
        world.box(-2f, 1f, -2f, 2f, 1.2f, 2f)
        val grid = bake()
        assertFalse(grid.isWalkable(Vector3f(0f, 0f, 0f)), "1 m of headroom for a 1.8 m agent")
        assertTrue(grid.isWalkable(Vector3f(0f, 1.2f, 0f)), "the slab's top")
        assertTrue(grid.isWalkable(Vector3f(3f, 0f, 0f)))
        val column = grid.spans(grid.cellX(0f), grid.cellZ(0f))
        assertEquals(1, column.count { grid.walkable[it] })
    }

    @Test
    fun ARamp_IsWalkable_ASteepOneIsNot() {
        world.floor(5f)
        world.ramp(-1f, 1f, 0f, 4f, 0f, 1.5f)
        world.ramp(2.5f, 4.5f, -4f, -2f, 0f, 4f)
        val grid = bake()
        assertTrue(grid.isWalkable(Vector3f(0f, 0.75f, 2f)), "21 degrees")
        assertFalse(grid.isWalkable(Vector3f(3.5f, 2f, -3f)), "63 degrees, over the 45 degree limit")
    }

    @Test
    fun DynamicBodies_AreNeitherFloorsNorObstacles() {
        world.floor(5f)
        val crate = world.box(-1f, 0f, -1f, 1f, 1f, 1f, "Crate")
        world.dynamic += crate.go
        val grid = bake()
        assertTrue(grid.isWalkable(Vector3f(0f, 0f, 0f)), "the floor under a crate that may move")
        assertFalse(grid.isWalkable(Vector3f(0f, 1f, 0f)), "and its top is no floor")
    }

    @Test
    fun TheGrid_KeepsTheSourceHash() {
        world.floor(2f)
        assertEquals(42L, NavBaker.bake(settings(2f), world, world.isStatic, sourceHash = 42L).sourceHash)
    }
}
