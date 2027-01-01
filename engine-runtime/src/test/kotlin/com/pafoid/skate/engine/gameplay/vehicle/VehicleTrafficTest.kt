package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class VehicleTrafficTest {
    private val line = requireNotNull(DrivingLine.through(listOf(Vector3f(), Vector3f(0f, 0f, 1000f)), loop = false))
    private val traffic = VehicleTraffic()

    private fun user(place: Float, side: Float = 0f, speed: Float = 20f, pace: Float? = 0.5f) =
        RoadUser(GameObject("Car"), place, side, speed, halfLength = 2f, halfWidth = 1f).also { it.pace = pace }

    private fun drive(me: RoadUser, vararg others: RoadUser, halfWidth: Float = 6f, noPassing: Boolean = false) =
        repeat(120) {
            val road = RoadAhead(line, halfWidth, freeSpeed = 50f, DriverLimits(1f, 1f), noPassing)
            traffic.update(me, others.toList(), road, 1f / 60f)
        }

    @Test
    fun Traffic_BehindASlowerCar_MovesOverToTheFreeSide() {
        drive(user(100f, pace = 1f), user(112f), user(112f, side = 2.8f))
        assertNotNull(traffic.passing)
        assertEquals(-2.8f, traffic.side, 0.05f)
    }

    @Test
    fun Traffic_WithoutRoomOrReasonToPass_StaysBehindAtTheirSpeed() {
        val slower = user(112f)
        for (attempt in listOf<() -> Unit>(
            { drive(user(100f, pace = 1f), slower, halfWidth = 2.5f) },
            { drive(user(100f, pace = 1f), slower, noPassing = true) },
            { drive(user(100f, pace = 0.5f), slower) },
        )) {
            traffic.reset()
            attempt()
            assertNull(traffic.passing)
            assertTrue(traffic.following && traffic.allowedSpeed < 21f && traffic.side == 0f)
        }
    }

    @Test
    fun Traffic_BesideAnotherCar_DoesNotSteerAcrossIt() {
        traffic.reset(3f)
        drive(user(100f, side = 3f), user(99f, side = 0.5f))
        assertTrue(traffic.side >= 0.5f + 2f, "at ${traffic.side}")
        traffic.reset(3f)
        drive(user(100f, side = 3f), user(80f, side = 0.5f))
        assertTrue(abs(traffic.side) < 0.1f, "at ${traffic.side}")
    }

    @Test
    fun Recovery_ThatReversingDoesNotFree_IsPutBackAfterTwoTries() {
        val recovery = VehicleRecovery()
        val here = Vector3f(1f, 0f, 1f)
        val steps = (0 until 10 * 60).map { recovery.update(here, lost = false, waits = false, 1f / 60f) }
        val changes = steps.zipWithNext().filter { (a, b) -> a != b }.map { it.second }
        assertEquals(2, changes.count { it == VehicleRecovery.Step.REVERSE })
        assertEquals(VehicleRecovery.Step.PUT_BACK, steps.last())
    }
}
