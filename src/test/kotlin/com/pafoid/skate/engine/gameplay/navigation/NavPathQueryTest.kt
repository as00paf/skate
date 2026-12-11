package com.pafoid.skate.engine.gameplay.navigation

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Paths on baked fake worlds: straight, around a wall, up a ramp and a step, unreachable goals, the budget. */
class NavPathQueryTest {

    private val world = FakeNavWorld()

    private fun bake(half: Float = 6f) = NavBaker.bake(settings(half), world, world.isStatic)

    @Test
    fun OpenFloor_TheStraightLine() {
        world.floor(6f)
        val grid = bake()
        val path = grid.findPath(Vector3f(-3f, 0f, -3f), Vector3f(3f, 0f, 3f))
        assertEquals(NavPathStatus.COMPLETE, path.status)
        assertEquals(listOf(Vector3f(-3f, 0f, -3f), Vector3f(3f, 0f, 3f)), path.points, "smoothed to its two ends")
    }

    @Test
    fun AWall_ThePathGoesRoundItsEnd_EveryLegWalkable() {
        world.floor(6f)
        world.box(-0.25f, 0f, -6f, 0.25f, 2f, 3f)
        val grid = bake()
        val from = Vector3f(-3f, 0f, 0f)
        val to = Vector3f(3f, 0f, 0f)
        val path = grid.findPath(from, to)
        assertEquals(NavPathStatus.COMPLETE, path.status)
        assertTrue(walkable(grid, path), "every leg walkable: ${path.points}")
        assertTrue(path.points.any { it.z > 3f + 0.3f }, "round the wall's end at z 3: ${path.points}")
        assertTrue(path.points.size in 3..5, "only the corners kept: ${path.points}")
        assertTrue(path.length < 2f * (dist2d(from, Vector3f(0f, 0f, 3.6f))) + 0.5f, "near the shortest way: ${path.length}")
        assertFalse(grid.raycast(from, to), "the straight line is blocked")
    }

    @Test
    fun ARamp_LeadsUpToAPlatform() {
        world.floor(6f)
        world.ramp(-1f, 1f, 0f, 4f, 0f, 1.5f)
        world.box(-1f, 0f, 4f, 1f, 1.5f, 5.5f)
        val grid = bake()
        val path = grid.findPath(Vector3f(-4f, 0f, -3f), Vector3f(0f, 1.5f, 4.75f))
        assertEquals(NavPathStatus.COMPLETE, path.status)
        assertEquals(1.5f, path.points.last().y, 1e-4f)
        assertTrue(walkable(grid, path))
        assertTrue(path.points.filter { it.y > 0.4f }.all { it.x in -1f..1f }, "up the ramp, not a wall: ${path.points}")
    }

    @Test
    fun AStepUp_IsTaken_AHigherLedge_IsNot() {
        world.floor(6f)
        world.box(1f, 0f, -2f, 4f, 0.3f, 2f)
        world.box(-4f, 0f, -2f, -1f, 0.6f, 2f)
        val grid = bake()
        val up = grid.findPath(Vector3f(0f, 0f, -4f), Vector3f(2.5f, 0.3f, 0f))
        assertEquals(NavPathStatus.COMPLETE, up.status, "a 0.3 m step under the 0.4 m step height")
        assertEquals(0.3f, up.points.last().y, 1e-4f)
        val ledge = grid.findPath(Vector3f(0f, 0f, -4f), Vector3f(-2.5f, 0.6f, 0f))
        assertEquals(NavPathStatus.PARTIAL, ledge.status, "0.6 m is too high to step up")
        assertEquals(0f, ledge.points.last().y, 1e-4f, "ends on the floor beside it")
        assertTrue(ledge.points.last().distance(Vector3f(-1f, 0f, 0f)) < 0.8f, "at the ledge's foot: ${ledge.points.last()}")
    }

    @Test
    fun AWalledInGoal_ThePathEndsAtTheNearestReachablePoint() {
        world.floor(6f)
        world.box(1f, 0f, -2f, 1.2f, 2f, 2f)
        world.box(4.8f, 0f, -2f, 5f, 2f, 2f)
        world.box(1f, 0f, -2.2f, 5f, 2f, -2f)
        world.box(1f, 0f, 2f, 5f, 2f, 2.2f)
        val grid = bake()
        val path = grid.findPath(Vector3f(-3f, 0f, 0f), Vector3f(2f, 0f, 0f))
        assertEquals(NavPathStatus.PARTIAL, path.status)
        assertTrue(path.partial)
        assertTrue(walkable(grid, path))
        val end = path.points.last()
        assertTrue(end.x < 1f && end.distance(Vector3f(2f, 0f, 0f)) < 2f, "outside the room, at its nearest side: $end")
    }

    @Test
    fun AGoalOverTheVoid_IsPartial_AStartOffTheFloor_Fails() {
        world.floor(3f)
        val grid = bake(6f)
        val toVoid = grid.findPath(Vector3f(0f, 0f, 0f), Vector3f(5.5f, 0f, 0f))
        assertEquals(NavPathStatus.PARTIAL, toVoid.status)
        assertTrue(toVoid.points.last().x > 2f, "to the floor's edge: ${toVoid.points}")
        assertEquals(NO_PATH, grid.findPath(Vector3f(5.5f, 0f, 5.5f), Vector3f(0f, 0f, 0f)))
    }

    @Test
    fun TheSearch_SpreadsOverSteps_WithTheSameResult() {
        world.floor(6f)
        world.box(-0.25f, 0f, -6f, 0.25f, 2f, 3f)
        val grid = bake()
        val from = Vector3f(-3f, 0f, 0f)
        val to = Vector3f(3f, 0f, 0f)
        val whole = NavPathQuery(grid, from, to).also { it.step(Int.MAX_VALUE) }
        val sliced = NavPathQuery(grid, from, to)
        var frames = 0
        while (!sliced.done) {
            assertTrue(sliced.step(25) <= 25)
            frames++
        }
        assertTrue(frames > 4, "a long search takes several frames at 25 steps: $frames")
        assertEquals(whole.expansions, sliced.expansions)
        assertEquals(whole.result, sliced.result)
        assertEquals(0, sliced.step(25), "nothing left to do")
    }

    @Test
    fun NearestWalkable_SnapsOntoTheFloor() {
        world.floor(3f)
        val grid = bake()
        assertEquals(Vector3f(1f, 0f, 1f), grid.nearestWalkable(Vector3f(1f, 0.3f, 1f), 1f))
        val off = grid.nearestWalkable(Vector3f(4f, 0f, 0f), 2f)!!
        assertTrue(off.x in 2.5f..3f && off.y == 0f, "$off")
        assertEquals(null, grid.nearestWalkable(Vector3f(5.9f, 0f, 5.9f), 1f))
    }

    @Test
    fun ALineEndingOnACellCorner_StopsInTheEndCell() {
        world.floor(6f)
        val grid = bake()
        assertTrue(grid.raycast(Vector3f(2.875f, 0f, 0.375f), Vector3f(3f, 0f, 0f)))
        assertTrue(grid.raycast(Vector3f(3f, 0f, 0f), Vector3f(-2f, 0f, -2f)))
        assertTrue(grid.raycast(Vector3f(1f, 0f, 1f), Vector3f(1f, 0f, -3f)))
    }
}
