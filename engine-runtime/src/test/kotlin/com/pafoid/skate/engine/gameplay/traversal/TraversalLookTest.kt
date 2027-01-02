package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TraversalLookTest {
    private val feet = Vector3f(0f, 0f, 0f)
    private val north = Vector3f(0f, 0f, 1f)
    private val c = TraversalComponent()

    private fun near(expected: Vector3f, actual: Vector3f) = assertEquals(0f, expected.distance(actual), 1e-4f,
        "$actual")

    @Test
    fun Look_WithNothingAhead_LooksDownTheWayAFewStridesOn() {
        val t = c.headLook
        near(Vector3f(0f, t.eyeHeight - t.dropAhead, t.distance), TraversalLook.target(feet, north, c))
    }

    @Test
    fun Look_AtTheObstacleTheSensorReadAhead_WhenInRange() {
        c.lastReading = TraversalResult(TraversalMove.VAULT, Vector3f(0f, 1f, 2f), Vector3f(0f, 0f, -1f), 1f, 2f)
        near(Vector3f(0f, 1f, 2f), TraversalLook.target(feet, north, c))
        c.lastReading = TraversalResult(TraversalMove.VAULT, Vector3f(0f, 1f, 20f), Vector3f(0f, 0f, -1f), 1f, 20f)
        near(Vector3f(0f, c.headLook.eyeHeight - c.headLook.dropAhead, c.headLook.distance), TraversalLook.target(feet,
            north, c))
    }

    @Test
    fun Look_LeavesALandingOrAnObstacleHeHasReached() {
        val ahead = Vector3f(0f, c.headLook.eyeHeight - c.headLook.dropAhead, c.headLook.distance)
        c.lastReading = TraversalResult(TraversalMove.VAULT, Vector3f(0f, 1f, 0.5f), Vector3f(0f, 0f, -1f), 1f, 0.5f)
        near(ahead, TraversalLook.target(feet, north, c))
    }

    @Test
    fun Look_WhileHanging_AtTheHands_AndClimbing_UpTheWall() {
        c.state = TraversalState.HANG
        c.hold = LedgeHold(Vector3f(0f, 2f, 1f), Vector3f(0f, 0f, -1f), Vector3f(-1f, 0f, 0f), -5f, 5f, 2f,
            null).also { it.offset = 1f }
        near(Vector3f(-1f, 2f, 1f), TraversalLook.target(feet, north, c))
        c.hold = null
        c.state = TraversalState.WALL_CLIMB
        c.climbHold = ClimbHold(ClimbKind.WALL, Vector3f(0f, 0f, -1f), Vector3f(0f, 1f, 0.7f), null)
        val up = TraversalLook.target(feet, north, c)
        assertEquals(1f + c.climbTuning.handHeight + c.headLook.climbLookUp, up.y, 1e-4f)
        assertEquals(0.7f + c.climbTuning.wallGap, up.z, 1e-4f, "on the wall's face")
    }
}
